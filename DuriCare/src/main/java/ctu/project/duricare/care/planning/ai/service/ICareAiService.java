package ctu.project.duricare.care.planning.ai.service;

import java.util.UUID;

import ctu.project.duricare.care.planning.ai.dto.CareAiView;

public interface ICareAiService {
    record Admission(CareAiView proposal, boolean replay) {
    }
    Admission create(byte[] body);
    CareAiView read(long farm, long zone, UUID id);
    CareAiView cancel(long farm, long zone, UUID id, long version);
}
