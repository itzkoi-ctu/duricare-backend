package ctu.project.duricare.care.planning.dto;

public record CareActor(long id, String role, Long farmId, long epoch, String email) {
}
