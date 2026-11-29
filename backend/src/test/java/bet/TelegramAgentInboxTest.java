package bet;

import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class TelegramAgentInboxTest extends PostgresTest {
    @Autowired TelegramBot bot;
    @Autowired ObjectMapper json;

    @Test void authenticatedRequestIsDurableDeduplicatedAndNeverExecutedAsABet() {
        var m=json.createObjectNode().put("message_id",41).put("text","/jackpot fais un bilan, puis teste Loto");
        m.set("chat",json.createObjectNode().put("id",1000).put("type","private"));
        m.set("from",json.createObjectNode().put("id",1000).put("is_bot",false));
        var update=json.createObjectNode().set("message",m);
        bot.handle(update); bot.handle(update);
        var row=db.queryForMap("SELECT * FROM telegram_agent_inbox");
        assertEquals("PENDING",row.get("state"));
        assertEquals("fais un bilan, puis teste Loto",row.get("text"));
        assertEquals(1,((TelegramClient.Recording)telegram).sent().size());
        assertEquals(0,db.queryForObject("SELECT count(*) FROM manual_bet",Integer.class));
    }
    @Test void allProjectRoutesSurviveTheDatabaseConstraintAndStaySeparated() {
        long id=100;
        for (String target : TelegramAgentRelay.PROJECTS.keySet()) {
            var m=json.createObjectNode().put("message_id",id++).put("text","/"+target+" bilan");
            m.set("chat",json.createObjectNode().put("id",1000).put("type","private"));
            m.set("from",json.createObjectNode().put("id",1000).put("is_bot",false));
            bot.handle(json.createObjectNode().set("message",m));
            assertEquals(1,db.queryForObject("SELECT count(*) FROM telegram_agent_inbox WHERE target=? AND text='bilan'",Integer.class,target));
        }
        assertEquals(6,db.queryForObject("SELECT count(*) FROM telegram_agent_inbox",Integer.class));
        assertEquals(0,db.queryForObject("SELECT count(*) FROM manual_bet",Integer.class));
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,()->db.update(
            "INSERT INTO telegram_agent_inbox(target,chat_id,message_id,text) VALUES ('unknown',1000,900,'bad')"));
    }
}
