from pathlib import Path
root=Path(__file__).resolve().parents[2]/'src/main/java/ctu/project/DuriCare/knowledge/governance'
entities={
'KnowledgePublicationHead':('knowledge_publication_head','sourceId','UUID',dict(version='long',generation='long',activePublicationId='UUID',pendingPublicationId='UUID',updatedAt='Instant')),
'KnowledgePublication':('knowledge_publication','id','UUID',dict(sourceId='UUID',revisionId='UUID',revisionNumber='int',generation='long',approvedRevisionVersion='long',decisionId='UUID',tierPolicyVersion='String',assessedTier='String',approvalBinding='json',approvalHash='hash',requestedBy='Long',requestedAt='Instant',requestReason='text',disclosureConfirmed='boolean',projectionVersion='int',manifest='json',manifestHash='hash',chunkCount='int',fingerprint='json',fingerprintHash='hash',status='status',acceptedRunId='UUID',activatedAt='Instant',supersededAt='Instant',revokedAt='Instant')),
'KnowledgePublicationJob':('knowledge_publication_job','id','UUID',dict(publicationId='UUID',kind='status',previousJobId='UUID',status='status',phase='status',createdAt='Instant',updatedAt='Instant',claimCount='long',maxClaims='int',nextAttemptAt='Instant',errorCode='status',fence='long',leaseOwner='UUID',leaseUntil='Instant',currentRunId='UUID',cleanupTarget='json')),
'KnowledgePublicationRun':('knowledge_publication_run','id','UUID',dict(jobId='UUID',publicationId='UUID',fence='long',status='status',startedAt='Instant',finishedAt='Instant',lastLeaseUntil='Instant',expectedPoints='int',verifiedPoints='int',verificationReceipt='json',receiptHash='hash',errorCode='status')),
'KnowledgePublicationEvent':('knowledge_publication_event','id','UUID',dict(sourceId='UUID',publicationId='UUID',jobId='UUID',runId='UUID',actorKind='status',actorUserId='Long',occurredAt='Instant',action='status',previousStatus='status',newStatus='status',reason='text',requestId='UUID',requestFingerprint='hash',operation='status',responseStatus='Integer',responseSnapshot='json'))
}
for name,(table,key,keytype,fields) in entities.items():
    text=f'''package ctu.project.DuriCare.knowledge.governance;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/** Explicit SQL owns constraints/transitions. Never serialize this mapping as a DTO. */
@Entity @Table(name="{table}") @Getter @Setter
public class {name} {{
    @Id private {keytype} {key};
'''
    for field,kind in fields.items():
        annotation=''
        if kind=='json':annotation='@JdbcTypeCode(SqlTypes.JSON) @Column(columnDefinition="jsonb") ';kind='String'
        elif kind in ['String','text']:annotation='@Column(columnDefinition="text") ';kind='String'
        elif kind=='status':annotation='@Column(length=32) ';kind='String'
        elif kind=='hash':annotation='@Column(length=64) ';kind='String'
        text+='    '+annotation+'private '+kind+' '+field+';\n'
    (root/(name+'.java')).write_bytes((text+'}\n').encode())
print('Generated five scalar JPA mappings; transitions remain SQL/service-owned')
