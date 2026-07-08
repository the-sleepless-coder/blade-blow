package org.ssafy.gamedataserver.clickhouse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.testcontainers.clickhouse.ClickHouseContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.utility.DockerImageName;

/**
 * ClickHouse DW 파이프라인(A 방식) 통합테스트.
 *
 * 테스트가 자체적으로 깨끗한 ClickHouse 컨테이너를 띄워서:
 *   1) schema.sql 적용 (damage_events / match_weapon_stats / 경기 grain MV)
 *   2) 샘플 hit/shots INSERT → MV가 경기 단위로 롤업
 *   3) 조회 시점 toDate 버킷 + JOIN으로 일자별 명중률/데미지 avg 집계
 *   4) 기대값과 비교(assert)
 *
 * 전제: 실행 PC에 Docker 데몬이 켜져 있어야 함.
 */
@Testcontainers
class ClickHouseDwPipelineTest {

    @Container
    static final ClickHouseContainer CLICKHOUSE = new ClickHouseContainer(
            DockerImageName.parse("clickhouse/clickhouse-server:24.3"));

    static Connection conn;

    @BeforeAll
    static void setup() throws Exception {
        conn = DriverManager.getConnection(
                CLICKHOUSE.getJdbcUrl(), CLICKHOUSE.getUsername(), CLICKHOUSE.getPassword());

        applySchema();
        insertSampleData();
    }

    @AfterAll
    static void tearDown() throws Exception {
        if (conn != null) {
            conn.close();
        }
    }

    private static void applySchema() throws Exception {
        String script;
        try (InputStream in = ClickHouseDwPipelineTest.class
                .getResourceAsStream("/clickhouse/schema.sql")) {
            assertTrue(in != null, "schema.sql 리소스를 찾을 수 없음");
            script = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        // 세미콜론 단위로 분리해 한 문장씩 실행 (문장 내부에는 ';'가 없음)
        try (Statement st = conn.createStatement()) {
            for (String stmt : script.split(";")) {
                if (stmt.isBlank()) {
                    continue;
                }
                st.execute(stmt);
            }
        }
    }

    private static void insertSampleData() throws Exception {
        try (Statement st = conn.createStatement()) {
            // hit 로그: m1·u234·BOW 3회(10,12,8), m1·u234·SWORD 1회(20),
            //           m1·u999·BOW 1회(15), m2·u234·BOW 1회(9)
            st.execute("INSERT INTO game_dw.damage_events VALUES "
                    + "(1,234,1,10,'BOW',  '2026-06-23 14:05:00'),"
                    + "(1,234,2,12,'BOW',  '2026-06-23 14:06:00'),"
                    + "(1,234,3, 8,'BOW',  '2026-06-23 14:07:00'),"
                    + "(1,234,4,20,'SWORD','2026-06-23 14:10:00'),"
                    + "(1,999,5,15,'BOW',  '2026-06-23 14:11:00'),"
                    + "(2,234,6, 9,'BOW',  '2026-06-23 16:02:00')");

            // 발사 수(match summary): ts = 경기 종료시각
            st.execute("INSERT INTO game_dw.match_weapon_stats (matchId,userId,weapon,shotsFired,ts) VALUES "
                    + "(1,234,'BOW',  10,'2026-06-23 14:30:00'),"
                    + "(1,234,'SWORD', 4,'2026-06-23 14:30:00'),"
                    + "(1,999,'BOW',  20,'2026-06-23 14:30:00'),"
                    + "(2,234,'BOW',  12,'2026-06-23 16:10:00')");
        }
    }

    @Test
    void 일자별_무기별_명중률_데미지_집계() throws Exception {
        String sql =
                "SELECT s.weapon, "
              + "       count() AS rows, "
              + "       avg(d.hits / s.shotsFired) AS avg_acc, "
              + "       avg(d.total_damage)        AS avg_dmg "
              + "FROM game_dw.match_weapon_stats s "
              + "INNER JOIN ( "
              + "    SELECT matchId, attackerId, weapon, "
              + "           countMerge(hits)       AS hits, "
              + "           sumMerge(total_damage) AS total_damage "
              + "    FROM game_dw.damage_match_user_weapon "
              + "    GROUP BY matchId, attackerId, weapon "
              + ") d ON d.matchId = s.matchId AND d.attackerId = s.userId AND d.weapon = s.weapon "
              + "WHERE toDate(s.ts) = toDate('2026-06-23') "
              + "GROUP BY s.weapon "
              + "ORDER BY s.weapon";

        Map<String, double[]> result = new HashMap<>(); // weapon -> [rows, avg_acc, avg_dmg]
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) {
                String weapon = rs.getString("weapon");
                double rows = rs.getDouble("rows");
                double avgAcc = rs.getDouble("avg_acc");
                double avgDmg = rs.getDouble("avg_dmg");
                result.put(weapon, new double[] {rows, avgAcc, avgDmg});
                System.out.printf("[2026-06-23] %-6s rows=%.0f avg_acc=%.4f avg_dmg=%.2f%n",
                        weapon, rows, avgAcc, avgDmg);
            }
        }

        // BOW: 경기 fact 3건 → 명중률 (3/10, 1/20, 1/12), 데미지 (30,15,9)
        double[] bow = result.get("BOW");
        assertEquals(3, bow[0], "BOW 경기 fact 행 수");
        assertEquals((0.30 + 0.05 + (1.0 / 12)) / 3, bow[1], 1e-4, "BOW 평균 명중률");
        assertEquals((30 + 15 + 9) / 3.0, bow[2], 1e-4, "BOW 평균 데미지");

        // SWORD: 경기 fact 1건 → 명중률 1/4=0.25, 데미지 20
        double[] sword = result.get("SWORD");
        assertEquals(1, sword[0], "SWORD 경기 fact 행 수");
        assertEquals(0.25, sword[1], 1e-4, "SWORD 평균 명중률");
        assertEquals(20.0, sword[2], 1e-4, "SWORD 평균 데미지");
    }
}
