package ctu.project.duricare.knowledge.publication.service;

import tools.jackson.databind.json.JsonMapper;

public final class PublicationCodecTestAccess {
    private PublicationCodecTestAccess() {
    }
    public static final JsonMapper JSON = PublicationCanonical.JSON;
}
