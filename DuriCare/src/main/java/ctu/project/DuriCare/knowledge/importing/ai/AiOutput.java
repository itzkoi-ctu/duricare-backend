package ctu.project.DuriCare.knowledge.importing.ai;

import ctu.project.DuriCare.knowledge.importing.*;
import static ctu.project.DuriCare.knowledge.importing.ImportDtos.*;
import tools.jackson.databind.JsonNode;
import java.util.*;

/** Exact OUTPUT-SCHEMA + UTF16/range semantics. No partial acceptance of invalid output. */
public final class AiOutput {
    public static final Set<String> TOPICS=Set.of("IRRIGATION","FERTILIZATION","GENERAL");
    public static final Set<String> STAGES=Set.of("KIEN_THIET_CO_BAN","XIET_NUOC","RA_HOA","DAU_TRAI","PHAT_TRIEN_TRAI","TRUOC_THU_HOACH","CHIN_THU_HOACH");
    public static final Set<String> FLAGS=Set.of("CONDITIONS_REVIEW","UNITS_REVIEW","TABLE_REVIEW","EXTRACTION_REVIEW","STAGE_UNCERTAIN","TOPIC_UNCERTAIN","CONTINUATION_REVIEW","HEADER_FOOTER_REVIEW");
    public record Suggestion(UUID suggestionId,UUID clientChunkKey,String title,String topic,String stage,String originalExcerpt,String content,String locator,List<Span> selectedSpans,String locatorStatus,String rationale,List<String> reviewFlags) { }
    public record Coverage(String selectedFirstBlockId,String selectedLastBlockId,int selectedUtf16,int consideredBlocks,int suggestedBlocks,int unselectedDocumentUtf16) { }
    public record Result(List<Suggestion> suggestions,Coverage coverage,List<String> warnings) { }
    private AiOutput() { }
    public static Result validate(byte[] content,String finish,Extraction e,AiBlocks.Selected selected) {
        if(!"stop".equals(finish)||content==null||content.length==0) throw new AiFailure(400,"invalid_output");
        try {
            var root=AiCanonical.parse(content,98304); AiCanonical.fields(root,"schemaVersion","outcome","suggestions");
            AiProtocol.fixed(root,"schemaVersion","KIA-OUTPUT-1"); String outcome=AiProtocol.text(root,"outcome");
            var items=root.get("suggestions"); if(!items.isArray()||items.size()>20||!Set.of("SUGGESTIONS","NO_SUGGESTIONS").contains(outcome)||outcome.equals("NO_SUGGESTIONS")!=items.isEmpty()) throw new AiFailure(400,"invalid_output");
            List<Suggestion> result=new ArrayList<>(); int last=-1,covered=0;
            for(JsonNode item:items) {
                AiCanonical.fields(item,"firstBlockId","lastBlockId","title","topic","stage","rationale","reviewFlags");
                String first=AiProtocol.text(item,"firstBlockId"),end=AiProtocol.text(item,"lastBlockId");
                int lo=AiBlocks.index(selected.blocks(),first),hi=AiBlocks.index(selected.blocks(),end);
                if(lo>hi||lo<=last) throw new AiFailure(400,"invalid_output");last=hi;covered+=hi-lo+1;
                String title=limited(item,"title",200),rationale=limited(item,"rationale",300);
                String topic=taxonomy(item.get("topic"),TOPICS),stage=taxonomy(item.get("stage"),STAGES);
                var flags=item.get("reviewFlags"); if(!flags.isArray()||flags.size()>8) throw new AiFailure(400,"invalid_output");
                Set<String> reviews=new TreeSet<>();for(var f:flags) if(!f.isString()||!FLAGS.contains(f.asString())||!reviews.add(f.asString())) throw new AiFailure(400,"invalid_output");
                if(topic==null)reviews.add("TOPIC_UNCERTAIN");if(stage==null)reviews.add("STAGE_UNCERTAIN");
                for(var block:selected.blocks().subList(lo,hi+1)) {reviews.addAll(block.flags());if("PDF_PAGE".equals(e.segments().get((int)block.segmentId()).locator().kind()))reviews.add("EXTRACTION_REVIEW");}
                var spans=AiBlocks.spans(e,selected.blocks(),first,end);String text=ImportChunking.content(e,spans),locator=ImportChunking.locator(e,spans);
                if(text.isBlank()||text.length()>8000||spans.size()>100||locator.length()>500) throw new AiFailure(400,"invalid_output");
                if(spans.size()>1)reviews.add("CONTINUATION_REVIEW");
                result.add(new Suggestion(UUID.randomUUID(),UUID.randomUUID(),title,topic,stage,text,text,locator,spans,"EXACT_SPAN",rationale,List.copyOf(reviews)));
            }
            var value=new Result(List.copyOf(result),new Coverage(selected.range().firstBlockId(),selected.range().lastBlockId(),selected.utf16(),selected.blocks().size(),covered,e.text().length()-selected.utf16()),e.warnings());
            if(AiCanonical.bytes(value).length>262144) throw new AiFailure(400,"invalid_output");return value;
        } catch(AiFailure|ImportFailure invalid) {throw new AiFailure(400,"invalid_output");}
    }
    private static String taxonomy(JsonNode n,Set<String> allowed) {
        if(n!=null&&n.isNull())return null;if(n==null||!n.isString()||!allowed.contains(n.asString()))throw new AiFailure(400,"invalid_output");return n.asString();
    }
    private static String limited(JsonNode n,String key,int max) {
        String raw=AiProtocol.text(n,key);String s=raw.strip();if(raw.length()>max||s.isEmpty()||s.length()>max)throw new AiFailure(400,"invalid_output");return s;
    }
}
