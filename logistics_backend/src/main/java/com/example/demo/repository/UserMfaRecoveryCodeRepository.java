package com.example.demo.repository;

import com.example.demo.entity.UserMfaRecoveryCode;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface UserMfaRecoveryCodeRepository extends JpaRepository<UserMfaRecoveryCode, Long> {

    List<UserMfaRecoveryCode> findByUserIdAndUsedFalse(Long userId);

    long countByUserIdAndUsedFalse(Long userId);

    void deleteByUserId(Long userId);
}
