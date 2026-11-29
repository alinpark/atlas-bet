package bet;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Locale;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Routes explicit Jackpot instructions into a durable inbox; never executes them. */
@Service
public class TelegramAgentRelay {
    private final JdbcTemplate db;
    private final TelegramClient client;
    private final TelegramClient.Settings settings;

    public TelegramAgentRelay(JdbcTemplate db, TelegramClient client, TelegramClient.Settings settings) {
        this.db = db; this.client = client; this.settings = settings;
    }

    public boolean handle(JsonNode message) {
        var chat = message.path("chat");
        long chatId = chat.path("id").asLong();
        if (!"private".equals(chat.path("type").asText()) || !settings.chats.contains(chatId)
            || message.path("from").path("id").asLong() != chatId || message.path("from").path("is_bot").asBoolean()) return false;
        String text = message.path("text").asText("").strip();
        String[] parts = text.split("\\s+", 2);
        String command = parts[0].split("@", 2)[0].toLowerCase(Locale.ROOT);
        var reply = message.path("reply_to_message");
        boolean directReply = !text.startsWith("/") && reply.path("from").path("is_bot").asBoolean()
            && reply.path("text").asText().startsWith("[Atlas Jackpot");
        if (!command.equals("/jackpot") && !directReply) return false;
        String instruction = directReply ? text : (parts.length > 1 ? parts[1].strip() : "");
        if (instruction.isEmpty()) {
            send(chatId, "Écrivez /jackpot suivi de votre instruction, ou répondez à un message Jackpot. "
                + "Exemple : /jackpot fais le bilan des derniers essais. "
                + "Codex relève la boîte toutes les 5 minutes lorsque le PC et l’application sont actifs. "
                + "Sinon les instructions restent en attente. Messages texte uniquement.");
            return true;
        }
        long messageId = message.path("message_id").asLong();
        if (messageId <= 0 || instruction.length() > 4000) {
            send(chatId, "Instruction invalide ou trop longue (4 000 caractères maximum)."); return true;
        }
        var ids = db.queryForList("""
            INSERT INTO telegram_agent_inbox(target,chat_id,message_id,text) VALUES ('jackpot',?,?,?)
            ON CONFLICT (chat_id,message_id) DO NOTHING RETURNING id
            """, Long.class, chatId, messageId, instruction);
        if (!ids.isEmpty()) send(chatId, "Instruction #" + ids.getFirst()
            + " enregistrée pour Codex. Elle sera traitée lorsque le PC et Codex sont actifs ; "
            + "vous recevrez ici la réponse ou une demande de précision.");
        return true;
    }

    private void send(long chatId, String text) {
        try {
            client.sendMessage(chatId, "[Atlas Jackpot · Codex] " + text, List.of());
        } catch (TelegramClient.TelegramException error) {
            // Receipt is optional: the instruction is already durable, and Bet polling must continue.
        }
    }
}
