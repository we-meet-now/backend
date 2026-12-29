package com.wemeetnow.chat_service;

import jakarta.annotation.PostConstruct;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.util.TimeZone;

@EnableJpaAuditing(auditorAwareRef = "auditorAware")
@EnableScheduling
@EnableFeignClients // MSA로 다른 서비스 호출 가능함
@SpringBootApplication
public class ChatServiceApplication {

	@PostConstruct
	public void setKstTimeZone() {
		TimeZone.setDefault(TimeZone.getTimeZone("Asia/Seoul"));
	}

	public static void main(String[] args) {
		SpringApplication.run(ChatServiceApplication.class, args);
	}

}
