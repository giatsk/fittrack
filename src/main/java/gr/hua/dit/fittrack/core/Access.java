package gr.hua.dit.fittrack.core;

import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;
import static gr.hua.dit.fittrack.core.Rule.require;

@Component
class Access {
    private final EntityManager em;
    private final ObjectProvider<Actor> actor;
    Access(EntityManager em, ObjectProvider<Actor> actor) {
        this.em = em;
        this.actor = actor;
    }

    Account me() {
        Actor principal = actor.getIfAvailable();
        require(principal != null, 401, "LOGIN_REQUIRED");
        Account account = em.find(Account.class, principal.id());
        require(account != null, 401, "LOGIN_REQUIRED");
        return account;
    }
    long role(String role) {
        Account a = me();
        require(role.equals(a.role), 403, "FORBIDDEN");
        return a.id;
    }
    <T> T get(Class<T> type, long id) {
        T row = em.find(type, id);
        require(row != null, 404, "NOT_FOUND");
        return row;
    }
    <T> T lock(Class<T> type, long id) {
        T row = em.find(type, id, LockModeType.PESSIMISTIC_WRITE);
        require(row != null, 404, "NOT_FOUND");
        return row;
    }
}
