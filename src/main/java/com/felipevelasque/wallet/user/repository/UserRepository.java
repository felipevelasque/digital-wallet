package com.felipevelasque.wallet.user.repository;

import com.felipevelasque.wallet.user.domain.Document;
import com.felipevelasque.wallet.user.domain.User;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface UserRepository extends JpaRepository<User, UUID> {

    Optional<User> findByEmail(String email);

    boolean existsByEmail(String email);

    boolean existsByDocument(Document document);

    /** Only the id: finding a payee does not need the rest of the user (password hash included). */
    @Query("select u.id from User u where u.email = :email")
    Optional<UUID> findIdByEmail(@Param("email") String email);

    @Query("select u.id from User u where u.document = :document")
    Optional<UUID> findIdByDocument(@Param("document") Document document);
}
