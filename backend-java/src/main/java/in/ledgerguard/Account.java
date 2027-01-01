package in.ledgerguard;

import jakarta.persistence.*;
import java.util.UUID;
import java.time.Instant;
import org.springframework.data.jpa.repository.*;

@Entity
@Table(name="accounts")
public class Account {
    @Id public UUID id;
    @Version public long version;
    public UUID userId;
    public String accountNumber, currency, status;
    public long balancePaise;
    public Instant createdAt;
}

interface Accounts extends JpaRepository<Account,UUID> {
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @org.springframework.data.jpa.repository.Query("select a from Account a where a.id=?1")
    java.util.Optional<Account> lock(UUID id);
    java.util.List<Account> findByUserIdOrderByAccountNumber(UUID id);
}
