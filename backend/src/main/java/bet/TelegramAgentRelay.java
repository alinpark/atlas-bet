package bet;

import com.fasterxml.jackson.databind.JsonNode;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

/** Routes explicit project instructions into isolated durable inboxes; never executes them. */
@Service
public class TelegramAgentRelay {
    static final Map<String, String> PROJECTS = Map.of(
        "jackpot", "Atlas Jackpot", "trade", "Atlas Trade", "bet", "Atlas Bet",
        "studio", "Atlas Studio", "immobilier", "Atlas Immobilier", "land", "Atlas Land Hunter");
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
        if (command.equals("/atlas")) {
            send(chatId, "Atlas", "Commandes Claude : /jackpot, /trade, /bet, /studio, /immobilier, /land. "
                + "Ajoutez votre instruction après la commande. Chaque projet a sa propre session Claude. "
                + "Vous pouvez aussi répondre à un message marqué « projet · Claude ».");
            return true;
        }
        String target = command.startsWith("/") ? command.substring(1) : "";
        target = switch (target) { case "trading" -> "trade"; case "landhunter", "land_hunter" -> "land"; default -> target; };
        boolean directReply = false;
        if (!text.startsWith("/") && reply.path("from").path("is_bot").asBoolean()) {
            String replyText = reply.path("text").asText();
            for (var project : PROJECTS.entrySet()) {
                // « · Codex » reste accepté : réponses aux messages envoyés avant la reprise par Claude.
                if (replyText.startsWith("[" + project.getValue() + " · Claude]")
                    || replyText.startsWith("[" + project.getValue() + " · Codex]")
                    || (project.getKey().equals("jackpot") && replyText.startsWith("[Atlas Jackpot · Recherche]"))) {
                    target = project.getKey(); directReply = true; break;
                }
            }
        }
        if (!PROJECTS.containsKey(target)) return false;
        String label = PROJECTS.get(target);
        String instruction = directReply ? text : (parts.length > 1 ? parts[1].strip() : "");
        if (instruction.isEmpty()) {
            send(chatId, label, "Écrivez /" + target + " suivi de votre instruction, ou répondez à un message de ce projet marqué Claude. "
                + "Exemple : /" + target + " fais le bilan. "
                + "Claude relève la boîte lorsque le PC et l’application sont actifs. "
                + "Sinon les instructions restent en attente. Messages texte uniquement.");
            return true;
        }
        long messageId = message.path("message_id").asLong();
        if (messageId <= 0 || instruction.length() > 4000) {
            send(chatId, label, "Instruction invalide ou trop longue (4 000 caractères maximum)."); return true;
        }
        var ids = db.queryForList("""
            INSERT INTO telegram_agent_inbox(target,chat_id,message_id,text) VALUES (?,?,?,?)
            ON CONFLICT (chat_id,message_id) DO NOTHING RETURNING id
            """, Long.class, target, chatId, messageId, instruction);
        if (!ids.isEmpty()) send(chatId, label, "Instruction #" + ids.getFirst()
            + " enregistrée pour " + label + " dans sa session Claude. Elle sera traitée lorsque le PC et Claude sont actifs ; "
            + "vous recevrez ici la réponse ou une demande de précision.");
        return true;
    }

    private void send(long chatId, String label, String text) {
        try {
            client.sendMessage(chatId, "[" + label + " · Claude] " + text, List.of());
        } catch (TelegramClient.TelegramException error) {
            // Receipt is optional: the instruction is already durable, and Bet polling must continue.
        }
    }
}
