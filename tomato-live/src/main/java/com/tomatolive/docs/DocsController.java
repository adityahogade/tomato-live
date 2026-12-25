package com.tomatolive.docs;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class DocsController {
	@GetMapping(value = "/docs", produces = "application/yaml")
	public Resource openApiSpecification() {
		return new ClassPathResource("public-docs/openapi.yaml");
	}
}
