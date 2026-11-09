package ctu.project.DuriCare.evaluation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.assertj.core.api.Assertions.*;

/** Standalone Maven entry, deliberately without SpringBootTest/application startup. */
class EvaluationExecutionTest {
    @TempDir Path temporary;
    @Test void executeFrozenPacketThroughProductionRetrievalAndBothRankings() throws Exception {
        Path packet=Path.of(System.getProperty("rageval.packet","docs/rag-eval-001/fixtures/synthetic-v1"));
        Path output=System.getProperty("rageval.output")==null?temporary.resolve("results"):Path.of(System.getProperty("rageval.output"));
        var parsed=EvaluationPacket.read(packet);int expected=parsed.questions().get("items").size()*ctu.project.DuriCare.agent.knowledge.KnowledgeProperties.Mode.values().length;
        var result=EvaluationRunner.execute(parsed,output);
        assertThat(result.get("realProviderCalls")).isEqualTo(0);
        @SuppressWarnings("unchecked") var rows=(List<Map<String,Object>>)result.get("results");
        assertThat(rows).hasSize(expected);
        var loaded=EvaluationPacket.JSON.readTree(output.resolve("results.json").toFile());
        assertThat(loaded.get("results").size()).isEqualTo(expected);
        assertThat(Files.readString(output.resolve("results.csv"))).contains("UNLABELED").doesNotContain("NaN","Infinity");
        assertThat(rows).allSatisfy(r->{assertThat(r.get("frozenQueryReads")).isEqualTo(1);assertThat(r.get("citationIdentityMatch")).isEqualTo(true);});
    }
}
