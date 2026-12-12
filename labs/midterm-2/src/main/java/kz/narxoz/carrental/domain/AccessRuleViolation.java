package kz.narxoz.carrental.domain;

/** A manager tried a change the rules forbid (own account, an ADMIN, granting ADMIN). */
public class AccessRuleViolation extends RuntimeException {

    public AccessRuleViolation(String message) {
        super(message);
    }
}
