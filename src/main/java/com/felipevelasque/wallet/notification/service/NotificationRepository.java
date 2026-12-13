package com.felipevelasque.wallet.notification.service;

import com.felipevelasque.wallet.notification.domain.Notification;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface NotificationRepository extends JpaRepository<Notification, UUID> {
}
