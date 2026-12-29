package uk.gov.defra.trade.imports.plants.configuration;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.DependsOn;
import software.amazon.awssdk.auth.credentials.DefaultCredentialsProvider;
import software.amazon.awssdk.http.apache5.Apache5HttpClient;
import software.amazon.awssdk.regions.Region;
import software.amazon.awssdk.services.sts.StsClient;

@Configuration
@DependsOn("proxyConfig")
public class AwsConfig {

  @Value("${aws.region}")
  private String region;

  @Bean
  public StsClient stsClient() {
    return StsClient.builder()
        .httpClientBuilder(Apache5HttpClient.builder())
        .region(Region.of(region))
        .credentialsProvider(DefaultCredentialsProvider.builder().build())
        .build();
  }
}
