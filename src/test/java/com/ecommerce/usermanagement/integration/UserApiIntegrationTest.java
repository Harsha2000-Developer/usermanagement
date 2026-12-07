package com.ecommerce.usermanagement.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ecommerce.usermanagement.event.KafkaTopics;
import com.ecommerce.usermanagement.event.outgoing.UserEvents;
import com.ecommerce.usermanagement.repository.OutboxRepository;
import com.ecommerce.usermanagement.repository.UserRepository;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.consumer.KafkaConsumer;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.kafka.core.KafkaAdmin;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Testcontainers;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Runs the whole service against real Postgres and Kafka: HTTP request, Flyway schema, JPA,
 * transactional outbox and delivery to Kafka. Skipped when Docker is not available.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(TestcontainersConfiguration.class)
@Testcontainers(disabledWithoutDocker = true)
class UserApiIntegrationTest {

    @Autowired
    private MockMvc mvc;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private OutboxRepository outboxRepository;
    @Autowired
    private KafkaAdmin kafkaAdmin;
    @Autowired
    private JsonMapper json;
    @MockitoBean
    private JwtDecoder jwtDecoder;

    @Test
    void registeringAUserStoresItAndPublishesAnEvent() throws Exception {
        UUID id = UUID.randomUUID();

        mvc.perform(post("/api/v1/users").with(customer(id)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Grace\",\"email\":\"Grace@Example.test\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value("grace@example.test"));

        assertThat(userRepository.findById(id)).isPresent();
        await().atMost(Duration.ofSeconds(20)).until(() -> outboxRepository.countByPublishedAtIsNull() == 0);

        List<JsonNode> events = readEvents(id.toString());
        assertThat(events).extracting(event -> event.get("type").asString()).contains(UserEvents.REGISTERED);
        assertThat(events.getFirst().get("data").get("userId").asString()).isEqualTo(id.toString());
        assertThat(events.getFirst().get("data").has("email")).isFalse();
    }

    @Test
    void duplicateEmailIsAConflictAndUpdatesPublishEvents() throws Exception {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        register(first, "first@example.test");
        register(second, "second@example.test");

        mvc.perform(put("/api/v1/users/" + second).with(customer(second)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Second\",\"email\":\"FIRST@example.test\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("USER_EMAIL_TAKEN"));

        mvc.perform(put("/api/v1/users/" + second).with(customer(second)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Renamed\",\"email\":\"second@example.test\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Renamed"));

        await().atMost(Duration.ofSeconds(20)).until(() -> outboxRepository.countByPublishedAtIsNull() == 0);
        assertThat(readEvents(second.toString())).extracting(event -> event.get("type").asString())
                .contains(UserEvents.REGISTERED, UserEvents.UPDATED);
    }

    @Test
    void adminListsProfilesButCustomersCannot() throws Exception {
        UUID id = UUID.randomUUID();
        register(id, id + "@example.test");

        mvc.perform(get("/api/v1/users").with(customer(id))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/users").param("size", "100").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").isNumber());
    }

    private void register(UUID id, String email) throws Exception {
        mvc.perform(post("/api/v1/users").with(customer(id)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"User\",\"email\":\"" + email + "\"}"))
                .andExpect(status().isCreated());
    }

    private List<JsonNode> readEvents(String key) {
        Map<String, Object> config = Map.of(
                ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,
                kafkaAdmin.getConfigurationProperties().get("bootstrap.servers"),
                ConsumerConfig.GROUP_ID_CONFIG, "test-" + UUID.randomUUID(),
                ConsumerConfig.AUTO_OFFSET_RESET_CONFIG, "earliest");
        List<JsonNode> found = new ArrayList<>();
        try (KafkaConsumer<String, String> consumer =
                     new KafkaConsumer<>(config, new StringDeserializer(), new StringDeserializer())) {
            consumer.subscribe(List.of(KafkaTopics.USERS));
            await().atMost(Duration.ofSeconds(20)).until(() -> {
                for (ConsumerRecord<String, String> record : consumer.poll(Duration.ofMillis(500))) {
                    if (key.equals(record.key())) {
                        found.add(json.readTree(record.value()));
                    }
                }
                return !found.isEmpty();
            });
            // Pick up any later events for the same key that arrived in the next poll.
            consumer.poll(Duration.ofSeconds(1)).forEach(record -> {
                if (key.equals(record.key())) {
                    found.add(json.readTree(record.value()));
                }
            });
        }
        return found;
    }

    private static org.springframework.test.web.servlet.request.RequestPostProcessor customer(UUID id) {
        return jwt().jwt(token -> token.subject(id.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER"));
    }
}
