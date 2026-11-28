package bet;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.test.web.servlet.MockMvc;
@AutoConfigureMockMvc
class SimulationApiTest extends PostgresTest {
 @Autowired Simulation simulation;@Autowired Pipeline pipeline;@Autowired TelegramOutbox outbox;@Autowired MockMvc mvc;
 Map<String,Object> run(String source){var today=LocalDate.now(Rows.PARIS);return simulation.run(source,"",today.minusDays(1),today,new BigDecimal("100"),new BigDecimal("10"),new BigDecimal("1"));}
 int count(Map<String,Object> data){return (Integer)((Map<?,?>)((Map<?,?>)data.get("fixed")).get("summary")).get("candidates");}
 @Test void requiresDeliveryAndNeverMixesDemoWithReal(){
   pipeline.runOnce();assertEquals(0,count(run("DEMO")));outbox.dispatch();assertEquals(3,count(run("DEMO")));assertEquals(0,count(run("DELIVERED")));assertEquals(0,count(run("RESEARCH")));
   db.update("UPDATE recommendation SET status='EXPIRED'");assertEquals(3,count(run("DEMO")));
   assertEquals(0,db.queryForObject("SELECT count(*) FROM manual_bet",Integer.class));
 }
 @Test void validatesDatesMoneyAndAuthentication() throws Exception {
   var date=LocalDate.now(Rows.PARIS);String url="/api/v1/observatory/simulation";
   mvc.perform(get(url).param("from",date.toString()).param("to",date.toString())).andExpect(status().isUnauthorized());
   mvc.perform(get(url).param("from",date.toString()).param("to",date.toString()).with(httpBasic("admin","test-admin"))).andExpect(status().isOk());
   assertThrows(ApiException.class,()->simulation.run("DEMO","",date,date,new BigDecimal("-1"),BigDecimal.ONE,BigDecimal.ONE));
   assertThrows(ApiException.class,()->simulation.run("DEMO","",date,date.plusDays(1),new BigDecimal("100"),BigDecimal.ONE,BigDecimal.ONE));
 }
 /** Stratégie demandée : favori Pinnacle ≤ 1,40, 50 % du capital, plafonds ignorés, argent fictif. */
 @Test void favouritesStrategyBetsHalfTheCapitalOnShortPricedFavouritesOnly(){
   db.update("INSERT INTO competition VALUES ('soccer_spain_la_liga','soccer','La Liga') ON CONFLICT DO NOTHING");
   String[][] games={{"fav-1","1.30","home"},{"fav-2","1.25","home"},{"no-fav","1.90","home"}};
   for(String[] g:games){
     db.update("INSERT INTO event VALUES (?,'soccer_spain_la_liga','odds-api',?,now()-interval '3 hours','COMPLETE')",g[0],g[0]);
     for(String side:new String[]{"home","away"}){
       db.update("INSERT INTO participant VALUES (?,'soccer',?) ON CONFLICT DO NOTHING",g[0]+side,g[0]+" "+side);
       db.update("INSERT INTO event_participant VALUES (?,?,?)",g[0],side,g[0]+side);
     }
     db.update("""
       INSERT INTO odds_snapshot(event_id,bookmaker,market,outcome,price,observed_at,updated_at,source)
       SELECT ?,b,'soccer_h2h',o,p::numeric,now()-interval '4 hours',now()-interval '4 hours','odds-api'
       FROM (VALUES ('pinnacle','home',?),('pinnacle','draw','5'),('pinnacle','away','9'),
                    ('winamax_fr','home',?),('betclic_fr','home','1.20')) x(b,o,p)""",g[0],g[1],g[1]);
   }
   db.update("INSERT INTO result_snapshot(event_id,source,observed_at,result) VALUES ('fav-1','test',now()-interval '1 minute','{\"winner\":\"home\"}')");
   db.update("INSERT INTO result_snapshot(event_id,source,observed_at,result) VALUES ('fav-2','test',now()-interval '1 hour','{\"winner\":\"away\"}')");
   var today=LocalDate.now(Rows.PARIS);
   var data=simulation.run("FAVORITES","",today.minusDays(1),today,new BigDecimal("200"),new BigDecimal("10"),new BigDecimal("50"));
   var s=(Map<?,?>)((Map<?,?>)data.get("proportional")).get("summary");
   assertEquals(2,s.get("candidates"),"le match à 1,90 n'est pas un favori ≤ 1,40");
   // 200 € : deux mises simultanées de 100 € (50 % du capital total) ; une gagnée à 1,30, une perdue.
   assertEquals(0,new BigDecimal("200.00").compareTo((BigDecimal)s.get("staked")));
   assertEquals(0,new BigDecimal("130.00").compareTo((BigDecimal)s.get("capital")));
   assertTrue(data.get("caveat").toString().contains("argent fictif"));
   // Résultat relevé tardivement : le pari est quand même réglé à la fin du match (coup d'envoi + 2 h 15).
   var first=((java.util.List<?>)((Map<?,?>)data.get("proportional")).get("bets")).stream().map(b->(Map<?,?>)b)
     .filter(b->"FAV-fav-1".equals(b.get("id"))).findFirst().orElseThrow();
   var kickoff=db.queryForObject("SELECT starts_at FROM event WHERE id='fav-1'",java.sql.Timestamp.class).toInstant();
   assertEquals(kickoff.plusSeconds(135*60),java.time.Instant.parse(first.get("settled_at").toString()));
   db.update("DELETE FROM result_snapshot WHERE event_id='fav-2'");
   var pending=(Map<?,?>)((Map<?,?>)simulation.run("FAVORITES","",today.minusDays(1),today,new BigDecimal("200"),new BigDecimal("10"),new BigDecimal("50")).get("proportional")).get("summary");
   assertEquals(1,pending.get("open"),"sans résultat : en attente, jamais perdu");assertEquals(0,pending.get("lost"));
   assertThrows(ApiException.class,()->simulation.run("DEMO","",today,today,new BigDecimal("200"),BigDecimal.TEN,new BigDecimal("50")),
     "50 % reste refusé hors de la stratégie favoris");
   assertEquals(0,db.queryForObject("SELECT count(*) FROM manual_bet",Integer.class));
 }
 @Autowired FreeFootballResults freeResults;
 /** Le suivi « favoris » a besoin du résultat de matchs sans pari virtuel : source gratuite, sans quota payant. */
 @Test void freeResultsSettleFinishedMatchesWithoutPaperBet(){
   freeResults.resetThrottle();
   db.update("INSERT INTO competition VALUES ('soccer_epl','soccer','Premier League') ON CONFLICT DO NOTHING");
   for(String id:new String[]{"free-1","other-1","free-late"}){
     String start=id.equals("free-late")?"now()-interval '1 hour'":"now()-interval '3 hours'";
     db.update("INSERT INTO event VALUES (?,'soccer_epl','odds-api',?,"+start+",'SCHEDULED')",id,id);
     for(String side:new String[]{"home","away"}){
       db.update("INSERT INTO participant VALUES (?,'soccer',?) ON CONFLICT DO NOTHING",id+side,id+" "+side);
       db.update("INSERT INTO event_participant VALUES (?,?,?)",id,side,id+side);
     }
   }
   pipeline.settle(java.time.Instant.now());
   assertEquals("COMPLETE",db.queryForObject("SELECT status FROM event WHERE id='free-1'",String.class));
   assertEquals("free-football:fotmob",db.queryForObject("SELECT source FROM result_snapshot WHERE event_id='free-1'",String.class));
   assertEquals("SCHEDULED",db.queryForObject("SELECT status FROM event WHERE id='other-1'",String.class),"aucune source : pas de résultat inventé");
   assertEquals("SCHEDULED",db.queryForObject("SELECT status FROM event WHERE id='free-late'",String.class),"match pas encore terminé");
 }
 @Test void researchAndDeliveredUseDistinctEvidenceAndRespectEndDate(){
   pipeline.runOnce();outbox.dispatch();
   String event=db.queryForObject("SELECT id FROM event WHERE competition='demo_soccer'",String.class);
   db.update("UPDATE event SET source='odds-api' WHERE id=?",event);
   db.update("""
       INSERT INTO research_observation(experiment_id,event_id,odds_id,reference_ids,fair_probability,edge)
       SELECT 'window-v1:soccer_france_ligue_one',s.event_id,s.id,'[]'::jsonb,0.5,0.03
       FROM odds_snapshot s WHERE s.event_id=? AND s.outcome='home' LIMIT 1
       """,event);
   assertEquals(1,count(run("DELIVERED")));assertEquals(1,count(run("RESEARCH")));assertEquals(2,count(run("DEMO")));
   db.update("INSERT INTO result_snapshot(event_id,source,observed_at,result) VALUES (?,'test',now()+interval '2 days','{\"winner\":\"home\"}')",event);
   var s=(Map<?,?>)((Map<?,?>)run("RESEARCH").get("fixed")).get("summary");assertEquals(1,s.get("open"));assertNull(s.get("roi"));
   db.update("DELETE FROM telegram_delivery");assertEquals(0,count(run("DELIVERED")));assertEquals(1,count(run("RESEARCH")));
 }
}
