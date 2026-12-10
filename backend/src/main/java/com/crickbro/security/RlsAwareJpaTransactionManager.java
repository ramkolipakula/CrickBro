package com.crickbro.security;

import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.Session;
import org.springframework.context.annotation.Primary;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.stereotype.Component;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.sql.PreparedStatement;
import java.util.UUID;

/**
 * Propagates the verified canonical user UUID into PostgreSQL's transaction-local GUC
 * {@code app.current_user_id} on every JPA transaction begin.
 * Because {@code is_local = true}, PostgreSQL automatically clears the setting on both
 * COMMIT and ROLLBACK before the connection returns to HikariCP or PgBouncer.
 */
@Component("transactionManager")
@Primary
public class RlsAwareJpaTransactionManager extends JpaTransactionManager {

    public RlsAwareJpaTransactionManager(EntityManagerFactory entityManagerFactory) {
        super(entityManagerFactory);
    }

    @Override
    protected void doBegin(Object transaction, TransactionDefinition definition) {
        super.doBegin(transaction, definition);
        EntityManagerFactory emf = getEntityManagerFactory();
        if (emf == null) {
            return;
        }
        EntityManagerHolder holder = (EntityManagerHolder) TransactionSynchronizationManager.getResource(emf);
        if (holder == null) {
            return;
        }
        EntityManager em = holder.getEntityManager();
        String uidValue = CurrentUserContext.currentUserId().map(UUID::toString).orElse("");
        em.unwrap(Session.class).doWork(connection -> {
            try (PreparedStatement ps = connection.prepareStatement("SELECT set_config('app.current_user_id', ?, true)")) {
                ps.setString(1, uidValue);
                ps.execute();
            }
        });
    }
}
