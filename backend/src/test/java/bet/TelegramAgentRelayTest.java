package bet;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

class TelegramAgentRelayTest {
    final ObjectMapper json = new ObjectMapper();
    final JdbcTemplate db = mock(JdbcTemplate.class);
    final TelegramClient.Recording client = new TelegramClient.Recording();
    final TelegramAgentRelay relay = new TelegramAgentRelay(db, client, new TelegramClient.Settings("", "1000", true));
    ObjectNode message(String text) {
        var m = json.createObjectNode().put("message_id", 42).put("text", text);
        m.set("chat", json.createObjectNode().put("id", 1000).put("type", "private"));
        m.set("from", json.createObjectNode().put("id", 1000).put("is_bot", false));
        return m;
    }
    @Test void acceptsExplicitInstructionAndDeduplicatesAcknowledgement() {
        when(db.queryForList(anyString(), eq(Long.class), eq("jackpot"), eq(1000L), eq(42L), eq("fais le bilan")))
            .thenReturn(List.of(7L), List.of());
        assertTrue(relay.handle(message("/jackpot fais le bilan")));
        assertTrue(relay.handle(message("/jackpot fais le bilan")));
        assertEquals(1, client.sent().size());
        assertTrue(client.sent().getFirst().get("text").toString().contains("#7"));
    }
    @Test void rejectsOtherUsersGroupsBotsAndForgedSenders() {
        var m = message("/jackpot bilan");
        ((ObjectNode)m.path("chat")).put("id", 2000); assertFalse(relay.handle(m));
        m=message("/jackpot bilan"); ((ObjectNode)m.path("chat")).put("type", "group"); assertFalse(relay.handle(m));
        m=message("/jackpot bilan"); ((ObjectNode)m.path("from")).put("id", 2000); assertFalse(relay.handle(m));
        m=message("/jackpot bilan"); ((ObjectNode)m.path("from")).put("is_bot", true); assertFalse(relay.handle(m));
        verifyNoInteractions(db); assertTrue(client.sent().isEmpty());
    }
    @Test void leavesExistingBetCommandsAndFreeTextAlone() {
        for (String text : List.of("/pause", "/today", "25", "/jackpotx bilan")) assertFalse(relay.handle(message(text)));
        verifyNoInteractions(db); assertTrue(client.sent().isEmpty());
    }
    @Test void receiptFailureDoesNotBlockTheSharedBot() {
        client.failing=true;
        when(db.queryForList(anyString(), eq(Long.class), eq("jackpot"), eq(1000L), eq(42L), eq("bilan"))).thenReturn(List.of(7L));
        assertTrue(relay.handle(message("/jackpot bilan")));
        assertTrue(relay.handle(message("/jackpot")));
    }
    @Test void repliesToJackpotAreRoutedAndHelpDoesNotCreateAJob() {
        assertTrue(relay.handle(message("/jackpot"))); verifyNoInteractions(db);
        var m=message("essaie une autre méthode");
        var reply=json.createObjectNode().put("text", "[Atlas Jackpot · Codex] Résultat");
        reply.set("from", json.createObjectNode().put("is_bot", true)); m.set("reply_to_message", reply);
        when(db.queryForList(anyString(), eq(Long.class), eq("jackpot"), eq(1000L), eq(42L), eq("essaie une autre méthode")))
            .thenReturn(List.of(8L));
        assertTrue(relay.handle(m));
        assertEquals(2,client.sent().size());
    }
    @Test void routesEveryProjectAndAliasesWithoutChangingTheInstruction() {
        for (String route : List.of("jackpot", "trade", "bet", "studio", "immobilier", "land", "trading", "landhunter", "land_hunter")) {
            String target = switch (route) { case "trading" -> "trade"; case "landhunter", "land_hunter" -> "land"; default -> route; };
            var m=message("/"+route+"@Atlas4YouBetBot teste ceci\nsans le modifier");
            assertTrue(relay.handle(m));
            verify(db, atLeastOnce()).queryForList(anyString(), eq(Long.class), eq(target), eq(1000L), eq(42L), eq("teste ceci\nsans le modifier"));
        }
    }
    @Test void projectRepliesStayInTheirOwnInboxAndExplicitCommandWins() {
        for (var project : TelegramAgentRelay.PROJECTS.entrySet()) {
            var m=message("suite");
            var reply=json.createObjectNode().put("text", "["+project.getValue()+" · Claude] Résultat");
            reply.set("from",json.createObjectNode().put("is_bot",true)); m.set("reply_to_message",reply);
            assertTrue(relay.handle(m));
            verify(db).queryForList(anyString(), eq(Long.class), eq(project.getKey()), eq(1000L), eq(42L), eq("suite"));
            m.put("text","/studio autre tâche"); assertTrue(relay.handle(m));
        }
        verify(db,times(6)).queryForList(anyString(),eq(Long.class),eq("studio"),eq(1000L),eq(42L),eq("autre tâche"));
    }
    @Test void unknownRoutesAndUnmarkedRepliesNeverLeakToAnInbox() {
        for (String text : List.of("/landx test", "/tradeall test", "studio", "bilan")) {
            var m=message(text);
            var reply=json.createObjectNode().put("text","[Atlas Bet] résultat sportif");
            reply.set("from",json.createObjectNode().put("is_bot",true)); m.set("reply_to_message",reply);
            assertFalse(relay.handle(m));
        }
        verifyNoInteractions(db);
    }
    @Test void projectMenuAndEmptyCommandsOnlyExplainUsage() {
        assertTrue(relay.handle(message("/atlas")));
        for(String target : TelegramAgentRelay.PROJECTS.keySet()) assertTrue(relay.handle(message("/"+target)));
        verifyNoInteractions(db);
        assertEquals(7,client.sent().size());
    }
}
