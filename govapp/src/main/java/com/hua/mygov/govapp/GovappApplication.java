package com.hua.mygov.govapp;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@EnableScheduling
@SpringBootApplication
public class GovappApplication {

	public static void main(String[] args) {
		SpringApplication.run(GovappApplication.class, args);
	}

}
