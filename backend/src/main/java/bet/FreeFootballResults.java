package bet;

import bet.Providers.Result;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Résultats gratuits (FotMob, football-data) de tous les vrais matchs de football terminés,
 * via le moteur. Sans eux, le suivi « favoris » restait bloqué : seuls les matchs d'un pari
 * virtuel recevaient un score payant. Score à 90 minutes uniquement ; un désaccord entre
 * sources ne produit aucun résultat. Au plus un appel toutes les 20 minutes.
 */
@Component
public class FreeFootballResults implements Providers.ResultsProvider {
    static final String SOURCE = "free-football";
    private static final Logger LOG = LoggerFactory.getLogger(FreeFootballResults.class);
    private static final Duration INTERVAL = Duration.ofMinutes(20);
    private final Providers.ProbabilityEngine engine;
    private Instant last = Instant.EPOCH;

    public FreeFootballResults(Providers.ProbabilityEngine engine) {
        this.engine = engine;
    }

    synchronized void resetThrottle() { last = Instant.EPOCH; }

    @Override public String name() { return SOURCE; }

    @Override public boolean free() { return true; }

    @Override
    public synchronized List<Result> results(List<Map<String, Object>> finished, Instant now) {
        if (finished == null || finished.isEmpty() || now.isBefore(last.plus(INTERVAL))) {
            return List.of();
        }
        last = now;
        List<Map<String, Object>> request = new ArrayList<>();
        Set<String> wanted = new HashSet<>();
        for (var event : finished) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", Rows.text(event, "id"));
            item.put("competition", Rows.text(event, "competition"));
            item.put("home", Rows.text(event, "home"));
            item.put("away", Rows.text(event, "away"));
            item.put("startsAt", Rows.instant(event, "starts_at").toString());
            request.add(item);
            wanted.add(Rows.text(event, "id"));
        }
        try {
            return parse(engine.footballResults(request), wanted, now);
        } catch (RuntimeException error) {
            LOG.warn("Résultats gratuits indisponibles : {}", error.getMessage());
            return List.of();
        }
    }

    static List<Result> parse(JsonNode body, Set<String> wanted, Instant now) {
        List<Result> results = new ArrayList<>();
        for (JsonNode item : body.path("results")) {
            String id = item.path("id").asText(""), winner = item.path("winner").asText("");
            if (!wanted.contains(id) || !Providers.OUTCOMES.get("soccer").contains(winner)) {
                continue;
            }
            results.add(new Result(id, winner, false, now, SOURCE + ":" + item.path("source").asText("?")));
        }
        return results;
    }
}
