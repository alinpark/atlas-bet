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
}
