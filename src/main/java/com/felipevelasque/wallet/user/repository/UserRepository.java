package com.felipevelasque.wallet.user.repository;

import com.felipevelasque.wallet.user.domain.Document;
import com.felipevelasque.wallet.user.domain.User;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    boolean existsByDocument(Document document);
}
