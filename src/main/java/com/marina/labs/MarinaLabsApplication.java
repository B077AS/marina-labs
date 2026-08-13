package com.marina.labs;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@EnableAsync
@SpringBootApplication
public class MarinaLabsApplication {

	public static void main(String[] args) {
		SpringApplication.run(MarinaLabsApplication.class, args);
	}

}
