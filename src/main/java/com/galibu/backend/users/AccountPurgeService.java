package com.galibu.backend.users;

import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Job diario que anonimiza las cuentas DEACTIVATED cuyo periodo de gracia
 * venció. Cada cuenta se procesa en su propia transacción para que un fallo
 * aislado no bloquee las demás.
 */
@Service
public class AccountPurgeService {

    private static final Logger log = LoggerFactory.getLogger(AccountPurgeService.class);

    private final UserRepository users;
    private final AccountAnonymizationService anonymizer;

    public AccountPurgeService(UserRepository users, AccountAnonymizationService anonymizer) {
        this.users = users;
        this.anonymizer = anonymizer;
    }

    @Scheduled(cron = "${app.account.purge-cron:0 30 3 * * *}")
    public void purgeDueAccounts() {
        long now = System.currentTimeMillis();
        List<User> due = users.findByAccountStatusAndPurgeAtLessThanEqual(
            User.STATUS_DEACTIVATED, now);
        if (due.isEmpty()) {
            return;
        }
        log.info("account purge start due={}", due.size());
        int purged = 0;
        for (User user : due) {
            try {
                if (anonymizer.anonymize(user.getId())) {
                    purged++;
                }
            } catch (Exception ex) {
                log.error("account purge failed userId={} error={}",
                    shortId(user.getId()), ex.getMessage(), ex);
            }
        }
        log.info("account purge done purged={}/{}", purged, due.size());
    }

    private static String shortId(String uid) {
        if (uid == null || uid.isBlank()) return "-";
        return uid.length() <= 8 ? uid : uid.substring(0, 8);
    }
}
