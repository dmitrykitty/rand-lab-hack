package pl.eppka.crm.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import pl.eppka.crm.account.Role;

/**
 * Marks a method of an {@link ApiOperations} bean as the handler of one {@code op} of the /api protocol,
 * in the same spirit as {@code @RequestMapping}. Signature: {@code Object handle(Account caller, RequestPayload payload)}.
 * The return value becomes {@code "dane"} of the response.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface ApiOperation {

    /** Name of the operation as sent by the frontend in {@code "op"}. */
    String value();

    /** Least privileged role allowed to call it; checked before the handler runs. */
    Role minimumRole() default Role.EMPLOYEE;

    /** Account changes lock {@code konta} before the caller is loaded (see AccountRepository#lockTable). */
    boolean locksAccounts() default false;
}
