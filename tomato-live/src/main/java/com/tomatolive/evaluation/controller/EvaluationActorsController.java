package com.tomatolive.evaluation.controller;

import com.tomatolive.evaluation.dto.EvaluationActorsRequest;
import com.tomatolive.evaluation.dto.EvaluationActorsResponse;
import com.tomatolive.evaluation.service.EvaluationActorsService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/eval")
@RequiredArgsConstructor
public class EvaluationActorsController {
	private final EvaluationActorsService evaluationActorsService;

	@PostMapping(path = "/actors", consumes = MediaType.APPLICATION_JSON_VALUE,
			produces = MediaType.APPLICATION_JSON_VALUE)
	public EvaluationActorsResponse createActors(
			@Valid @RequestBody EvaluationActorsRequest request) {
		return evaluationActorsService.createActors(request);
	}
}
