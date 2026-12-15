package com.galibu.backend.wallet;

import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WalletTransactionRepository extends JpaRepository<WalletTransaction, String> {

    List<WalletTransaction> findByUserIdOrderByCreatedAtDesc(String userId);

    List<WalletTransaction> findByUserIdOrderByCreatedAtDesc(String userId, Pageable pageable);
}
