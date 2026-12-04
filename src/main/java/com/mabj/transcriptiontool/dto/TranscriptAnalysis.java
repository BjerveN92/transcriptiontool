package com.mabj.transcriptiontool.dto;

import java.util.List;

/** JSON-kontraktet mot frontend. */
public record TranscriptAnalysis(String correctedText, List<String> summary, List<String> actionItems) {}
