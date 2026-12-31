package uk.gov.defra.trade.imports.plants.integration;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static uk.gov.defra.trade.imports.plants.testsupport.TraderOrganisationTestSupport.ORGANISATION_ID;
import static uk.gov.defra.trade.imports.plants.testsupport.TraderOrganisationTestSupport.withOrganisation;

import java.util.List;
import org.bson.Document;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.mongodb.MongoDBContainer;
import org.testcontainers.utility.DockerImageName;
import tools.jackson.databind.json.JsonMapper;
import uk.gov.defra.trade.imports.plants.filter.RequestTracingFilter;
import uk.gov.defra.trade.imports.plants.notification.NotificationAggregate;
import uk.gov.defra.trade.imports.plants.notification.NotificationDto;
import uk.gov.defra.trade.imports.plants.notification.SaveNotificationDto;
import uk.gov.defra.trade.imports.plants.testsupport.ContainerImages;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@AutoConfigureTestRestTemplate
@ActiveProfiles("integration-test")
abstract class IntegrationBase {

  @LocalServerPort
  int port;

  @Autowired
  protected MockMvc mockMvc;

  @Autowired
  protected MongoTemplate mongoTemplate;

  @Autowired
  protected JsonMapper objectMapper;

  @Value(RequestTracingFilter.TRACE_ID_HEADER_PROPERTY)
  protected String traceIdHeader;

  static final DockerImageName MONGO_IMAGE = ContainerImages.named("mongo");

  static MongoDBContainer MONGO_CONTAINER = new MongoDBContainer(MONGO_IMAGE).withReplicaSet();

  static {
    MONGO_CONTAINER.start();
  }

  @DynamicPropertySource
  static void setProperties(DynamicPropertyRegistry registry) {
    registry.add("spring.data.mongodb.uri", MONGO_CONTAINER::getReplicaSetUrl);
    registry.add("spring.data.mongodb.ssl.enabled", () -> "false");
  }

  NotificationAggregate createNewNotification(String traceId) throws Exception {
    return createNewNotification(traceId, List.of());
  }

  NotificationAggregate createNewNotification(String traceId, List<Document> fulfilments)
      throws Exception {
    MvcResult result = mockMvc.perform(withOrganisation(post("/notifications"), ORGANISATION_ID)
            .header(traceIdHeader, traceId)
            .contentType(MediaType.APPLICATION_JSON)
            .content(objectMapper.writeValueAsString(
                SaveNotificationDto.of(NotificationDto.builder().fulfilments(fulfilments).build()))))
        .andExpect(status().isOk())
        .andReturn();
    return objectMapper.readValue(
        result.getResponse().getContentAsString(), NotificationAggregate.class);
  }

}
