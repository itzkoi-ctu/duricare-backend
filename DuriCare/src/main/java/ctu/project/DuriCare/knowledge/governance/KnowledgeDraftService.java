package ctu.project.DuriCare.knowledge.governance;

import ctu.project.DuriCare.auth.*;
import ctu.project.DuriCare.expert.ExpertAuthorization;
import jakarta.persistence.*;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.Clock;
import java.util.*;
import java.util.stream.Collectors;
import static ctu.project.DuriCare.knowledge.governance.GovernanceDtos.*;

@Service
@Transactional(readOnly = true)
public class KnowledgeDraftService implements IKnowledgeDraftService {
    private final KnowledgeSourceRepository sources;
    private final KnowledgeRevisionRepository revisions;
    private final KnowledgeChunkRepository chunks;
    private final KnowledgeAuditRepository audits;
    private final UserRepository users;
    private final GovernanceAccountRepository accounts;
    private final CurrentUserContext context;
    private final ExpertAuthorization experts;
    private final EntityManager em;
    private final Clock clock;
    private final GovernanceSchemaCheck schema;

    public KnowledgeDraftService(KnowledgeSourceRepository sources, KnowledgeRevisionRepository revisions,
                                 KnowledgeChunkRepository chunks, KnowledgeAuditRepository audits,
                                 UserRepository users, GovernanceAccountRepository accounts,
                                 CurrentUserContext context, ExpertAuthorization experts, EntityManager em,
                                 @Qualifier("knowledgeGovernanceClock") Clock clock,GovernanceSchemaCheck schema) {
        this.sources=sources; this.revisions=revisions; this.chunks=chunks; this.audits=audits;
        this.users=users; this.accounts=accounts; this.context=context; this.experts=experts; this.em=em; this.clock=clock; this.schema=schema;
    }

    private User actor(boolean write) {
        var identity = context.getCurrentUser();
        if (identity.systemInvocation() || (identity.role()!=Role.ADMIN && identity.role()!=Role.EXPERT)) throw new ForbiddenException();
        User user = users.findByEmail(identity.email()).orElseThrow(ForbiddenException::new);
        // Refresh after obtaining the row lock; open-in-view may have cached an earlier account read.
        // SHARE blocks account changes while remaining compatible with the integrated
        // EXPERT profile guard's FOR SHARE on this account (profile -> account).
        if (write) em.refresh(user, LockModeType.PESSIMISTIC_READ);
        if (!user.isEnabled() || user.getRole()!=identity.role() || user.getFarmId()!=null) throw new ForbiddenException();
        if (write && user.getRole()==Role.EXPERT) {
            var profile = accounts.lockProfile(user.getId()).orElseThrow(ForbiddenException::new);
            em.refresh(profile, LockModeType.PESSIMISTIC_WRITE);
            experts.requireVerifiedExpert();
        } else if (user.getRole()==Role.EXPERT && accounts.profile(user.getId()).isEmpty()) {
            throw new ForbiddenException();
        }
        schema.requireReady();
        return user;
    }

    private KnowledgeSource visible(UUID id, User actor) {
        return sources.visibleOne(id, actor.getRole()==Role.ADMIN ? null : actor.getId()).orElseThrow(GovernanceException::missing);
    }

    @Override @Transactional
    public CreatedResponse create(CreateRequest request) {
        User actor = actor(true);
        if (request == null) throw new GovernanceException(400, "validation");
        var valid = GovernanceValidation.draft(request.metadata(), request.chunks(), clock);
        if (valid.chunks().stream().anyMatch(c -> c.chunkId()!=null)) throw new GovernanceException(400, "invalid_chunk_id");
        var now = clock.instant();
        var source = new KnowledgeSource();
        source.setOwnerUserId(actor.getId()); source.setCreatedAt(now); source.setUpdatedAt(now);
        sources.saveAndFlush(source);
        var revision = new KnowledgeSourceRevision();
        revision.setSourceId(source.getId()); revision.setMetadata(valid.metadata());
        revision.setCreatedAt(now); revision.setUpdatedAt(now);
        revisions.saveAndFlush(revision);
        replaceChunks(revision.getId(), valid.chunks());
        source.setLatestRevision(revision);
        sources.flush();
        event(source, revision, actor, "SOURCE_CREATED", null, Map.of("groups", List.of("metadata", "chunks")));
        return new CreatedResponse(sourceDto(source, labels(List.of(actor.getId()))), revisionDto(revision));
    }

    @Override
    public PageResponse<SourceResponse> list(int page, int size, RevisionStatus status) {
        User actor=actor(false);
        var found=sources.visible(actor.getRole()==Role.ADMIN ? null : actor.getId(), status,
                paging(page, size, "createdAt"));
        var names=labels(found.getContent().stream().map(KnowledgeSource::getOwnerUserId).distinct().toList());
        return new PageResponse<>(found.stream().map(s -> sourceDto(s,names)).toList(),page,size,found.getTotalElements(),found.getTotalPages());
    }

    @Override
    public SourceResponse source(UUID id) {
        var source=visible(id,actor(false));
        return sourceDto(source,labels(List.of(source.getOwnerUserId())));
    }

    @Override
    public RevisionResponse revision(UUID id) {
        User actor=actor(false);
        var revision=revisions.findById(id).orElseThrow(GovernanceException::missing);
        visible(revision.getSourceId(),actor);
        return revisionDto(revision);
    }

    @Override @Transactional
    public RevisionResponse save(UUID id, SaveRequest request) {
        User actor=actor(true);
        var revision=revisions.findById(id).orElseThrow(GovernanceException::missing);
        var source=visible(revision.getSourceId(),actor);
        if (!source.getOwnerUserId().equals(actor.getId())) throw new ForbiddenException();
        em.refresh(source,LockModeType.PESSIMISTIC_WRITE);
        em.refresh(revision,LockModeType.PESSIMISTIC_WRITE);
        if (revision.getStatus()!=RevisionStatus.DRAFT) throw GovernanceException.conflict("invalid_transition");
        if (request==null) throw new GovernanceException(400,"validation");
        GovernanceValidation.version(request.version());
        if (!request.version().equals(revision.getVersion())) throw GovernanceException.conflict("stale_version");
        var valid=GovernanceValidation.draft(request.metadata(),request.chunks(),clock);
        var previous=chunks.findByRevisionIdOrderByPosition(id);
        Set<UUID> known=previous.stream().map(KnowledgeChunkRevision::getChunkId).collect(Collectors.toSet());
        if (valid.chunks().stream().anyMatch(c -> c.chunkId()!=null && !known.contains(c.chunkId())))
            throw new GovernanceException(400,"invalid_chunk_id");
        long oldVersion=revision.getVersion();
        chunks.deleteAll(previous);
        chunks.flush(); // Release unique positions before reinserting the new ordered draft.
        replaceChunks(id,valid.chunks());
        revision.setMetadata(valid.metadata()); revision.setUpdatedAt(clock.instant());
        revision.setDraftSaveSequence(revision.getDraftSaveSequence()+1);
        revisions.flush();
        source.setUpdatedAt(clock.instant()); sources.flush();
        event(source,revision,actor,"DRAFT_SAVED",oldVersion,
                Map.of("groups",List.of("metadata","chunks"), "previousChunkIds",known.stream().map(UUID::toString).sorted().toList(),
                        "currentChunkIds",chunks.findByRevisionIdOrderByPosition(id).stream().map(c -> c.getChunkId().toString()).toList()));
        return revisionDto(revision);
    }

    @Override
    public PageResponse<AuditResponse> history(UUID id,int page,int size) {
        visible(id,actor(false));
        var found=audits.findBySourceId(id,paging(page,size,"occurredAt"));
        var names=labels(found.stream().map(KnowledgeAuditEvent::getActorUserId).distinct().toList());
        return new PageResponse<>(found.stream().map(a -> new AuditResponse(a.getId(),a.getSourceId(),a.getRevisionId(),
                a.getAssignmentId(),a.getActorUserId(),names.get(a.getActorUserId()),a.getOccurredAt(),a.getAction(),
                a.getPreviousStatus(),a.getNewStatus(),a.getReason(),a.getPreviousVersion(),a.getNewVersion(),a.getMetadata())).toList(),
                page,size,found.getTotalElements(),found.getTotalPages());
    }

    private Pageable paging(int page,int size,String timestamp) {
        if(page<0 || size<1 || size>100) throw new GovernanceException(400,"invalid_page");
        return PageRequest.of(page,size,Sort.by(Sort.Order.desc(timestamp),Sort.Order.desc("id")));
    }
    private Map<Long,String> labels(Collection<Long> ids) {
        if(ids.isEmpty()) return Map.of();
        return accounts.labels(ids).stream().collect(Collectors.toMap(GovernanceAccountRepository.Label::getId,
                l -> l.getName()==null ? "Quản trị viên" : l.getName()));
    }
    private SourceResponse sourceDto(KnowledgeSource s,Map<Long,String> names) {
        var r=s.getLatestRevision();
        return new SourceResponse(s.getId(),s.getOwnerUserId(),names.get(s.getOwnerUserId()),s.getCreatedAt(),
                s.getUpdatedAt(),s.getVersion(),summary(r),r.getId());
    }
    private RevisionSummary summary(KnowledgeSourceRevision r) {
        return new RevisionSummary(r.getId(),r.getSourceId(),r.getRevisionNumber(),r.getStatus(),r.getMetadata().title(),
                r.getVersion(),r.getSubmittedAt(),r.getUpdatedAt());
    }
    private RevisionResponse revisionDto(KnowledgeSourceRevision r) {
        return new RevisionResponse(r.getId(),r.getSourceId(),r.getRevisionNumber(),r.getStatus(),r.getMetadata().title(),
                r.getVersion(),r.getSubmittedAt(),r.getUpdatedAt(),r.getBaseRevisionId(),r.getMetadata(),
                chunks.findByRevisionIdOrderByPosition(r.getId()).stream().map(c -> new ChunkResponse(c.getChunkId(),c.getPosition(),c.getTitle(),
                        c.getTopic(),c.getStage(),c.getContent(),c.getOriginalExcerpt(),c.getLocator(),c.getApplicabilityNotes(),c.getMeasurementNotes())).toList(),
                r.getCreatedAt(),r.getClosedAt(),r.getTierPolicyVersion(),null,null,null,null);
    }
    private void replaceChunks(UUID revisionId,List<Chunk> inputs) {
        var result=new ArrayList<KnowledgeChunkRevision>();
        for(int i=0;i<inputs.size();i++) {
            var in=inputs.get(i); var c=new KnowledgeChunkRevision();
            c.setRevisionId(revisionId); c.setChunkId(in.chunkId()==null ? UUID.randomUUID():in.chunkId()); c.setPosition(i);
            c.setTitle(in.title()); c.setTopic(in.topic()); c.setStage(in.stage()); c.setContent(in.content());
            c.setOriginalExcerpt(in.originalExcerpt()); c.setLocator(in.locator()); c.setApplicabilityNotes(in.applicabilityNotes());
            c.setMeasurementNotes(in.measurementNotes()); result.add(c);
        }
        chunks.saveAllAndFlush(result);
    }
    private void event(KnowledgeSource s,KnowledgeSourceRevision r,User actor,String action,Long oldVersion,Map<String,Object> metadata) {
        var a=new KnowledgeAuditEvent(); a.setSourceId(s.getId()); a.setRevisionId(r.getId()); a.setActorUserId(actor.getId());
        a.setOccurredAt(clock.instant()); a.setAction(action); a.setPreviousStatus(oldVersion==null ? null : RevisionStatus.DRAFT);
        a.setNewStatus(RevisionStatus.DRAFT); a.setPreviousVersion(oldVersion); a.setNewVersion(r.getVersion()); a.setMetadata(metadata);
        audits.saveAndFlush(a);
    }
}
