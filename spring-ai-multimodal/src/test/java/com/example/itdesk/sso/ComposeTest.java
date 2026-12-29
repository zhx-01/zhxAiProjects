package com.example.itdesk.sso;

import java.util.Properties;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;

import static org.assertj.core.api.Assertions.assertThat;

class ComposeTest {
    private static Properties yaml(Resource resource) {
        var factory = new YamlPropertiesFactoryBean();
        factory.setResources(resource);
        return factory.getObject();
    }

    @Test
    void bootStartsComposeWithoutStoppingSharedServices() throws Exception {
        var app = yaml(new ClassPathResource("application.yml"));
        assertThat(app).containsEntry("spring.docker.compose.lifecycle-management", "start-only");
        Class.forName("org.springframework.boot.docker.compose.core.DockerCompose");
    }

    @Test
    void localSearchServicesHaveHealthChecksAndPersistentData() {
        var compose = yaml(new FileSystemResource("compose.yaml"));
        for (var service : new String[]{"milvus", "elasticsearch"}) {
            var prefix = "services." + service + ".";
            assertThat(compose.getProperty(prefix + "healthcheck.test[0]")).isEqualTo("CMD");
        }
        assertThat(compose)
            .containsEntry("services.milvus.volumes[0]", "milvus-data:/var/lib/milvus")
            .containsEntry("services.elasticsearch.volumes[0]", "es-data:/usr/share/elasticsearch/data")
            .containsEntry("services.milvus.ports[0]", "127.0.0.1:19530:19530")
            .containsEntry("services.elasticsearch.ports[0]", "127.0.0.1:9200:9200");
    }
}
