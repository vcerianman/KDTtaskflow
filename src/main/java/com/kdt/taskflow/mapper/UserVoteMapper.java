package com.kdt.taskflow.mapper;

import com.kdt.taskflow.domain.UserVote;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.Optional;

@Mapper
public interface UserVoteMapper {

    int upsert(UserVote vote);

    Optional<UserVote> findByVoterAndTarget(@Param("voterId") Long voterId,
                                            @Param("targetId") Long targetId);

    /** Sum of all positive vote values (upvotes) received by target user. */
    long sumLikesByTargetId(@Param("targetId") Long targetId);

    /** Sum of absolute negative vote values (downvotes) received by target user. */
    long sumDislikesByTargetId(@Param("targetId") Long targetId);

    /** Net sum of all vote values received by target user. */
    long sumScoreByTargetId(@Param("targetId") Long targetId);

    int delete(@Param("voterId") Long voterId,
               @Param("targetId") Long targetId);
}
