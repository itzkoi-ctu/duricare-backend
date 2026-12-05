package ctu.project.duricare.knowledge.importing.ai.port;

import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;

import ctu.project.duricare.knowledge.importing.ai.client.AiProvider;
import ctu.project.duricare.knowledge.importing.ai.dto.AiJobState;
import ctu.project.duricare.knowledge.importing.ai.dto.AiOutput;

/** Each persistence operation owns one short transaction; provider I/O stays in the worker. */
public interface AiJobLifecycle {
    boolean healthy();
    boolean enabled();
    void failed();
    void cancellation(BiConsumer<Long, UUID> action);
    List<AiJobState.JobKey> dueJobs();
    AiJobState.Dispatch claim(AiJobState.JobKey key);
    AiJobState.Job currentJob(AiJobState.Dispatch dispatch);
    AiOutput.Result reconstruct(AiJobState.Dispatch dispatch, AiProvider.Reply reply);
    void finish(AiJobState.Dispatch dispatch, AiProvider.Reply reply, AiOutput.Result result);
    List<AiJobState.JobKey> sweepJobs();
    void sweep(AiJobState.JobKey key);
    void disableQueued(AiJobState.JobKey key);
}
