package com.kova;

import org.springframework.boot.SpringApplication;

public class TestKovaApplication {

	public static void main(String[] args) {
		SpringApplication.from(KovaApplication::main).with(TestcontainersConfiguration.class).run(args);
	}

}
