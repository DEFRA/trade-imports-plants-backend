package uk.gov.defra.trade.imports.plants.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static uk.gov.defra.trade.imports.plants.testsupport.TraderOrganisationTestSupport.ORGANISATION_ID;
import static uk.gov.defra.trade.imports.plants.testsupport.TraderOrganisationTestSupport.withOrganisation;

import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.Timer;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.springframework.beans.factory.annotation.Autowired;
import uk.gov.defra.trade.imports.plants.notification.AuditContext;
import uk.gov.defra.trade.imports.plants.notification.NotificationAggregate;
import uk.gov.defra.trade.imports.plants.notification.NotificationDto;
import uk.gov.defra.trade.imports.plants.notification.NotificationService;

class TimingIT extends IntegrationBase {

  @Autowired private MeterRegistry meterRegistry;
  @Autowired private NotificationService notificationService;

  @Test
  void postNotification_shouldAddOneCallToItsControllerAndServiceTimers() throws Exception {
    String controllerTimer = "controller.postNotification.time";
    String serviceTimer = "service.saveNotification.time";
    long controllerBefore = timerCount(controllerTimer);
    long serviceBefore = timerCount(serviceTimer);

    createNewNotification("timing-it");

    assertThat(timerCount(controllerTimer)).isEqualTo(controllerBefore + 1);
    assertThat(timerCount(serviceTimer)).isEqualTo(serviceBefore + 1);
  }

  @Test
  void getFulfilments_shouldAddOneCallToItsControllerAndServiceTimers() throws Exception {
    String controllerTimer = "controller.getFulfilments.time";
    String serviceTimer = "service.findFulfilmentsView.time";
    String referenceNumber = createNewNotification("timing-it").getReferenceNumber();
    long controllerBefore = timerCount(controllerTimer);
    long serviceBefore = timerCount(serviceTimer);

    mockMvc
        .perform(
            withOrganisation(
                get("/notifications/{referenceNumber}/fulfilments", referenceNumber),
                ORGANISATION_ID))
        .andExpect(status().isOk());

    assertThat(timerCount(controllerTimer)).isEqualTo(controllerBefore + 1);
    assertThat(timerCount(serviceTimer)).isEqualTo(serviceBefore + 1);
  }

  @Test
  void replace_shouldAddOneCallToItsServiceTimer() throws Throwable {
    NotificationAggregate draft = createNewNotification("timing-it");
    NotificationDto content =
        NotificationDto.builder().concurrencyToken(draft.getConcurrencyToken()).build();

    assertAddsOneCallTo(
        "service.replace.time",
        () -> notificationService.replace(draft.getReferenceNumber(), content, ORGANISATION_ID));
  }

  @Test
  void copyNotification_shouldAddOneCallToItsServiceTimer() throws Throwable {
    NotificationAggregate draft = createNewNotification("timing-it");

    assertAddsOneCallTo(
        "service.copyNotification.time",
        () ->
            notificationService.copyNotification(
                draft.getReferenceNumber(), draft.getConcurrencyToken(), ORGANISATION_ID));
  }

  @Test
  void findDashboardPage_shouldAddOneCallToItsServiceTimer() throws Throwable {
    assertAddsOneCallTo(
        "service.findDashboardPage.time",
        () -> notificationService.findDashboardPage(1, null, null, ORGANISATION_ID));
  }

  @Test
  void submitNotification_shouldAddOneCallToItsServiceTimer() throws Throwable {
    String referenceNumber = createNewNotification("timing-it").getReferenceNumber();

    assertAddsOneCallTo(
        "service.submitNotification.time",
        () -> notificationService.submitNotification(referenceNumber, ORGANISATION_ID));
  }

  @Test
  void amendNotification_shouldAddOneCallToItsServiceTimer() throws Throwable {
    String referenceNumber = createSubmittedNotification();

    assertAddsOneCallTo(
        "service.amendNotification.time",
        () -> notificationService.amendNotification(referenceNumber, ORGANISATION_ID));
  }

  @Test
  void cancelAmendNotification_shouldAddOneCallToItsServiceTimer() throws Throwable {
    String referenceNumber = createSubmittedNotification();
    notificationService.amendNotification(referenceNumber, ORGANISATION_ID);

    assertAddsOneCallTo(
        "service.cancelAmendNotification.time",
        () -> notificationService.cancelAmendNotification(referenceNumber, ORGANISATION_ID));
  }

  @Test
  void softDeleteNotification_shouldAddOneCallToItsServiceTimer() throws Throwable {
    String referenceNumber = createNewNotification("timing-it").getReferenceNumber();

    assertAddsOneCallTo(
        "service.softDeleteNotification.time",
        () -> notificationService.softDeleteNotification(referenceNumber, ORGANISATION_ID));
  }

  @Test
  void findAllReferenceNumbers_shouldAddOneCallToItsServiceTimer() throws Throwable {
    assertAddsOneCallTo(
        "service.findAllReferenceNumbers.time",
        () -> notificationService.findAllReferenceNumbers(0));
  }

  @Test
  void deleteByReferenceNumbers_shouldAddOneCallToItsServiceTimer() throws Throwable {
    String referenceNumber = createNewNotification("timing-it").getReferenceNumber();

    assertAddsOneCallTo(
        "service.deleteByReferenceNumbers.time",
        () ->
            notificationService.deleteByReferenceNumbers(
                List.of(referenceNumber), new AuditContext("timing-it", "timing-it-user")));
  }

  private String createSubmittedNotification() throws Exception {
    String referenceNumber = createNewNotification("timing-it").getReferenceNumber();
    notificationService.submitNotification(referenceNumber, ORGANISATION_ID);
    return referenceNumber;
  }

  private void assertAddsOneCallTo(String timerName, Executable serviceCall) throws Throwable {
    long before = timerCount(timerName);

    serviceCall.execute();

    assertThat(timerCount(timerName)).isEqualTo(before + 1);
  }

  private long timerCount(String name) {
    return meterRegistry.find(name).timers().stream().mapToLong(Timer::count).sum();
  }
}
