package com.kdt.taskflow.service.impl;

import com.kdt.taskflow.domain.User;
import com.kdt.taskflow.domain.UserVote;
import com.kdt.taskflow.dto.UserReputationResponse;
import com.kdt.taskflow.dto.VoteRequest;
import com.kdt.taskflow.dto.VoteResponse;
import com.kdt.taskflow.mapper.UserMapper;
import com.kdt.taskflow.mapper.UserVoteMapper;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserVoteServiceImplTest {

    private UserVoteMapper userVoteMapper;
    private UserMapper userMapper;
    private UserVoteServiceImpl userVoteService;
    private Validator validator;

    @BeforeEach
    void setUp() {
        userVoteMapper = mock(UserVoteMapper.class);
        userMapper = mock(UserMapper.class);
        userVoteService = new UserVoteServiceImpl(userVoteMapper, userMapper);
        validator = Validation.buildDefaultValidatorFactory().getValidator();
    }

    @Test
    void voteAllowsIntegersGreaterThanOneHundredAndLessThanMinusOneHundred() {
        User voter = makeUser(1L, "alice");
        User target = makeUser(2L, "bob");
        when(userMapper.findByUsername("alice")).thenReturn(Optional.of(voter));
        when(userMapper.findById(2L)).thenReturn(Optional.of(target));

        int[] scores = {2, 150, 10000, -2, -250, -10000, 0};
        for (int score : scores) {
            VoteRequest req = new VoteRequest(score);
            assertTrue(validator.validate(req).isEmpty(), "Expected valid VoteRequest for " + score);

            UserVote savedVote = new UserVote(1L, 2L, score);
            savedVote.setCreatedAt(OffsetDateTime.now());
            savedVote.setUpdatedAt(OffsetDateTime.now());
            when(userVoteMapper.findByVoterAndTarget(1L, 2L)).thenReturn(Optional.of(savedVote));

            VoteResponse res = userVoteService.vote("alice", 2L, req);
            assertEquals(1L, res.voterId());
            assertEquals(2L, res.targetId());
            assertEquals(score, res.voteType());
        }

        verify(userVoteMapper, org.mockito.Mockito.times(scores.length)).upsert(any(UserVote.class));
    }

    @Test
    void voteRejectsNullVoteTypeAndSelfVoting() {
        assertFalse(validator.validate(new VoteRequest(null)).isEmpty());

        User alice = makeUser(1L, "alice");
        when(userMapper.findByUsername("alice")).thenReturn(Optional.of(alice));
        when(userMapper.findById(1L)).thenReturn(Optional.of(alice));

        assertThrows(IllegalArgumentException.class, () -> userVoteService.vote("alice", 1L, null));
        assertThrows(IllegalArgumentException.class, () -> userVoteService.vote("alice", 1L, new VoteRequest(null)));
        assertThrows(IllegalArgumentException.class, () -> userVoteService.vote("alice", 1L, new VoteRequest(5)));
    }

    @Test
    void getReputationReturnsAnyIntegerMyVoteAndAggregatedScore() {
        User voter = makeUser(1L, "alice");
        User target = makeUser(2L, "bob");
        when(userMapper.findById(2L)).thenReturn(Optional.of(target));
        when(userMapper.findByUsername("alice")).thenReturn(Optional.of(voter));
        when(userVoteMapper.sumLikesByTargetId(2L)).thenReturn(650L);
        when(userVoteMapper.sumDislikesByTargetId(2L)).thenReturn(100L);
        when(userVoteMapper.sumScoreByTargetId(2L)).thenReturn(550L);
        when(userVoteMapper.findByVoterAndTarget(1L, 2L)).thenReturn(Optional.of(new UserVote(1L, 2L, 250)));

        UserReputationResponse rep = userVoteService.getReputation(2L, "alice");
        assertEquals(2L, rep.targetId());
        assertEquals("bob", rep.targetUsername());
        assertEquals(650L, rep.likes());
        assertEquals(100L, rep.dislikes());
        assertEquals(550L, rep.reputationScore());
        assertEquals(250, rep.myVote());

        when(userVoteMapper.sumLikesByTargetId(2L)).thenReturn(0L);
        when(userVoteMapper.sumDislikesByTargetId(2L)).thenReturn(999L);
        when(userVoteMapper.sumScoreByTargetId(2L)).thenReturn(-999L);
        when(userVoteMapper.findByVoterAndTarget(1L, 2L)).thenReturn(Optional.of(new UserVote(1L, 2L, -999)));
        UserReputationResponse negativeRep = userVoteService.getReputation(2L, "alice");
        assertEquals(0L, negativeRep.likes());
        assertEquals(999L, negativeRep.dislikes());
        assertEquals(-999L, negativeRep.reputationScore());
        assertEquals(-999, negativeRep.myVote());
    }

    private User makeUser(Long id, String username) {
        User u = new User();
        u.setId(id);
        u.setUsername(username);
        return u;
    }
}
