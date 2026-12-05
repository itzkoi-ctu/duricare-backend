package ctu.project.duricare.knowledge.publication.service;

import org.springframework.beans.factory.ListableBeanFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.core.io.ResourceLoader;

import ctu.project.duricare.knowledge.publication.client.QdrantPublicationVector;
import ctu.project.duricare.knowledge.publication.config.PublicationConfig;
import ctu.project.duricare.knowledge.publication.port.PublicationEmbeddingPort;
import ctu.project.duricare.knowledge.publication.port.PublicationVectorPort;
import ctu.project.duricare.knowledge.retrieval.client.QdrantGovernedQuery;
import ctu.project.duricare.knowledge.retrieval.port.GovernedQueryPort;

/** Explicit opt-in. No provider is resolved for all-OFF or API-only startup. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "knowledge.publication.bindings.enabled", havingValue = "true")
@ConditionalOnExpression("${knowledge.publication.worker-enabled:false} or ${knowledge.governed-retrieval.enabled:false}")
public class PublicationProviderBindings {
    @Bean
    PublicationBindingPlan publicationBindingPlan(Environment env, ResourceLoader resources, ListableBeanFactory beans,
            PublicationConfig config) {
        return PublicationBindingPlan.load(env, resources, beans, config);
    }

    @Bean
    @ConditionalOnProperty(name = "knowledge.publication.worker-enabled", havingValue = "true")
    PublicationEmbeddingPort publicationEmbeddingPort(PublicationBindingPlan plan) {
        return plan.embedding("RETRIEVAL_DOCUMENT");
    }

    @Bean
    @ConditionalOnProperty(name = "knowledge.publication.worker-enabled", havingValue = "true")
    PublicationVectorPort publicationVectorPort(PublicationBindingPlan plan) {
        return new QdrantPublicationVector(plan.vectorClient(), plan.fingerprint(), plan.legacy());
    }

    @Bean
    @ConditionalOnProperty(name = "knowledge.governed-retrieval.enabled", havingValue = "true")
    GovernedQueryPort governedQueryPort(PublicationBindingPlan plan) {
        return new QdrantGovernedQuery(plan.vectorClient(), plan.embedding("RETRIEVAL_QUERY"), plan.fingerprint(),
                plan.legacy(), plan.contentField());
    }
}
