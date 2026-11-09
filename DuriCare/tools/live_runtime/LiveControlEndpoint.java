package ctu.project.DuriCare.knowledge.governance;

import ctu.project.DuriCare.agent.knowledge.*;
import ctu.project.DuriCare.auth.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.*;
import java.util.*;
import static ctu.project.DuriCare.knowledge.governance.LiveRecord.require;

/** Private companion endpoint; absent from the application JAR and disabled by default. */
@RestController
@ConditionalOnProperty(name="rag.live.control-api.enabled",havingValue="true")
@RequestMapping("/api/admin/rag-live")
final class LiveControlEndpoint {
    private final LiveRecord record;private final LiveBudget budget;private final GovernedRetrievalService retrieval;
    private final GovernedGateService gate;private final CurrentUserContext user;
    LiveControlEndpoint(LiveRecord record,LiveBudget budget,GovernedRetrievalService retrieval,GovernedGateService gate,CurrentUserContext user){this.record=record;this.budget=budget;this.retrieval=retrieval;this.gate=gate;this.user=user;}
    void admin(){if(user.getCurrentUser().role()!=Role.ADMIN)throw new ForbiddenException();}
    @GetMapping("/query/{id}") Object status(@PathVariable String id){admin();return Map.of("queryId",id,"state",Objects.requireNonNullElse(budget.command(id),Map.of("status","NOT_STARTED")));}
    @PostMapping("/query") Object query(@RequestBody Map<String,String> body)throws Exception{
        admin();require(body.keySet().equals(Set.of("queryId"))&&record.real!=null,"EXACT_QUERY_REQUEST");
        String id=body.get("queryId");require(record.real.allowed(id)&&record.real.node("inputs.queries").has(id),"QUERY_NOT_APPROVED");
        record.activeAuthority();require(budget.remainingMillis()>7000,"QUERY_WINDOW_MARGIN");
        require(budget.beginCommand(id),"QUERY_ALREADY_STARTED_NO_REPLAY");
        var evidence=new GovernedEvidence();var hits=retrieval.search(record.real.node("inputs.queries").path(id).asText(),null,null,evidence);
        record.activeAuthority();require(budget.remainingMillis()>7000,"GATE_B_WINDOW_MARGIN");
        String answer=gate.admitAnswer(evidence,"TEST deterministic harness output; no model was called.");
        var result=Map.of("queryId",id,"hits",hits,"diagnostic",evidence.diagnostics(),"admitted",evidence.used(),"evidence",evidence.references(),"answer",answer,"llmCalls",0,"professionalAcceptance","NOT_ASSESSED");
        budget.completeCommand(id,result);return result;
    }
}
