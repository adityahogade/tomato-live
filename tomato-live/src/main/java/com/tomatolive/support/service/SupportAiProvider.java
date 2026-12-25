package com.tomatolive.support.service;

public interface SupportAiProvider {
	SupportTopic classify(String question);
}
