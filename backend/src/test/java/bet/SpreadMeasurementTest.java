package bet;

import static org.junit.jupiter.api.Assertions.*;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** Cohorte spread-v1 : écart sans seuil, mesuré à part, jamais transformé en pari test. */
class SpreadMeasurementTest extends PostgresTest {
    @Autowired Observatory observatory;

    /** Pinnacle 2/4/4 (prix juste domicile 0,5) ; Winamax domicile 2,2 (+10 %) ou 1,8 (−10 %). */
    void fixture(String homePrice) {
        var f=new SixCompetitionsTest();f.db=db;f.newFixture();
        db.update("UPDATE research_experiment SET capture_enabled=true WHERE id LIKE 'spread-v1:%'");
        db.update("UPDATE event SET starts_at=now()+interval '55 minutes'");
        db.update("UPDATE odds_snapshot SET price=?::numeric WHERE bookmaker='winamax_fr' AND outcome='home'",homePrice);
    }
    int count(String table) { return db.queryForObject("SELECT count(*) FROM "+table,Integer.class); }
    Map<?,?> spread(String competition) { return (Map<?,?>)observatory.laboratory("spread-v1:"+competition).get("spread"); }

    @Test void negativeEdgesAreMeasuredButNeverBecomeTestBets() {
        fixture("1.8");
        assertEquals(0,observatory.capture());
        assertEquals(0,count("research_observation"));
        assertEquals(6,count("spread_measurement"));
        var row=db.queryForMap("SELECT * FROM spread_measurement WHERE experiment_id='spread-v1:soccer_epl'");
        assertEquals("winamax_fr",row.get("bookmaker"));assertEquals("home",row.get("outcome"));
        assertEquals(-0.10,Rows.decimal(row,"edge").doubleValue(),1e-9);
        assertEquals(6,db.queryForObject("SELECT count(*) FROM research_scan WHERE reason='Écart mesuré'",Integer.class));
        assertEquals(0,observatory.capture());
        assertEquals(6,count("spread_measurement"));
        var s=spread("soccer_epl");
        assertEquals(1L,s.get("measured"));assertEquals(0L,s.get("ge0"));assertEquals(0L,s.get("ge3"));
        var review=(Map<?,?>)s.get("review");
        assertEquals(6L,review.get("measured"));assertEquals(0L,review.get("hits"));
        assertEquals("MESURE EN COURS",review.get("status"));
        // Échéance de revue atteinte : moins de 2 % d'écarts ≥ 3 % sur les six compétitions réunies.
        db.update("UPDATE research_experiment SET started_at=now()-interval '57 days' WHERE id LIKE 'spread-v1:%'");
        assertEquals("PISTE CLOSE — ÉCARTS TROP RARES",((Map<?,?>)spread("soccer_epl").get("review")).get("status"));
        // Le tableau de bord ne présente aucun de ces matchs comme « observé en paper ».
        @SuppressWarnings("unchecked") var events=(List<Map<String,Object>>)observatory.dashboard().get("events");
        assertTrue(events.stream().allMatch(e->((List<?>)e.get("observations")).isEmpty()));
    }

    @Test void positiveEdgesFeedBothCohortsSeparately() {
        fixture("2.2");
        assertEquals(6,observatory.capture()); // observations window-v1 seulement
        assertEquals(6,count("research_observation"));
        assertEquals(0,db.queryForObject("SELECT count(*) FROM research_observation WHERE experiment_id LIKE 'spread-v1:%'",Integer.class));
        assertEquals(6,count("spread_measurement"));
        var s=spread("soccer_spain_la_liga");
        assertEquals(1L,s.get("ge3"));
        assertEquals(0.10,Rows.decimal(Map.of("v",s.get("mean_edge")),"v").doubleValue(),1e-9);
        var books=(List<?>)s.get("by_bookmaker");
        assertEquals(1,books.size());assertEquals("winamax_fr",((Map<?,?>)books.getFirst()).get("bookmaker"));
        db.update("UPDATE research_experiment SET started_at=now()-interval '57 days' WHERE id LIKE 'spread-v1:%'");
        assertEquals("ÉCARTS À EXAMINER PAR COMPÉTITION ET BOOKMAKER",((Map<?,?>)spread("soccer_epl").get("review")).get("status"));
        // Une expérience à seuil n'expose pas de synthèse d'écart.
        assertNull(observatory.laboratory("window-v1:soccer_epl").get("spread"));
    }

    @Test void closingIsCheckedOnceAndNeverSubstituted() {
        fixture("2.2");observatory.capture();
        // Relevé de clôture frais pour cinq matchs, aucun pour le sixième.
        db.update("UPDATE odds_snapshot SET observed_at=now()-interval '5 minutes',updated_at=now()-interval '5 minutes'");
        db.update("DELETE FROM research_observation");
        db.update("DELETE FROM odds_snapshot WHERE event_id='soccer_epl' AND bookmaker='pinnacle'");
        db.update("UPDATE event SET starts_at=now()-interval '1 minute'");
        observatory.capture();
        assertEquals(6,db.queryForObject("SELECT count(*) FROM spread_measurement WHERE closed_at IS NOT NULL",Integer.class));
        assertEquals(5,db.queryForObject("SELECT count(*) FROM spread_measurement WHERE close_edge IS NOT NULL",Integer.class));
        assertNull(db.queryForMap("SELECT close_edge FROM spread_measurement WHERE event_id='soccer_epl'").get("close_edge"));
        var s=spread("soccer_france_ligue_one");
        assertEquals(1L,s.get("closed"));
        assertEquals(0.10,Rows.decimal(Map.of("v",s.get("mean_close_edge")),"v").doubleValue(),1e-9);
        assertEquals(0L,spread("soccer_epl").get("closed"));
    }
}
