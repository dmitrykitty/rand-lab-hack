package pl.eppka.crm.api;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import org.springframework.aop.support.AopUtils;
import org.springframework.context.ApplicationContext;
import org.springframework.core.MethodIntrospector;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Component;
import org.springframework.util.ReflectionUtils;
import pl.eppka.crm.account.Account;

/** Maps {@code op} names to handler methods collected from all {@link ApiOperations} beans at startup. */
@Component
public class OperationRegistry {

    private final Map<String, RegisteredOperation> operations = new HashMap<>();

    public OperationRegistry(ApplicationContext context) {
        context.getBeansWithAnnotation(ApiOperations.class).values().forEach(this::register);
    }

    public Optional<RegisteredOperation> find(String name) {
        return Optional.ofNullable(operations.get(name));
    }

    public Map<String, RegisteredOperation> all() {
        return Map.copyOf(operations);
    }

    private void register(Object bean) {
        Class<?> type = AopUtils.getTargetClass(bean);
        Map<Method, ApiOperation> methods = MethodIntrospector.selectMethods(type,
                (MethodIntrospector.MetadataLookup<ApiOperation>) method ->
                        AnnotatedElementUtils.findMergedAnnotation(method, ApiOperation.class));
        methods.forEach((method, annotation) -> {
            Class<?>[] parameters = method.getParameterTypes();
            if (parameters.length != 2 || parameters[0] != Account.class || parameters[1] != RequestPayload.class) {
                throw new IllegalStateException("@ApiOperation method must take (Account, RequestPayload): " + method);
            }
            Method invocable = AopUtils.selectInvocableMethod(method, bean.getClass());
            ReflectionUtils.makeAccessible(invocable);  // handlers are package-private on purpose
            RegisteredOperation previous = operations.put(annotation.value(),
                    new RegisteredOperation(annotation, bean, invocable));
            if (previous != null) {
                throw new IllegalStateException("Duplicate @ApiOperation: " + annotation.value());
            }
        });
    }

    /** One registered handler together with its access rules. */
    public record RegisteredOperation(ApiOperation rules, Object bean, Method method) {

        public Object invoke(Account caller, RequestPayload payload) {
            if (!caller.role().atLeast(rules.minimumRole())) {
                throw ApiException.forbidden();
            }
            try {
                return method.invoke(bean, caller, payload);
            } catch (InvocationTargetException e) {
                if (e.getCause() instanceof RuntimeException runtime) {
                    throw runtime;
                }
                throw new IllegalStateException(e.getCause());
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
    }
}
