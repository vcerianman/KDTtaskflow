package com.kdt.taskflow.dto;

public record UserReputationResponse(
        Long targetId,
        String targetUsername,
        long likes,
        long dislikes,
        long reputationScore,
        Integer myVote // integer vote score, or null if current user hasn't voted
) {
}
