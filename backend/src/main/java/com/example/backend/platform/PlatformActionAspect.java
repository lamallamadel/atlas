package com.example.backend.platform;

import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.context.expression.MethodBasedEvaluationContext;
import org.springframework.core.DefaultParameterNameDiscoverer;
import org.springframework.core.ParameterNameDiscoverer;
import org.springframework.expression.EvaluationContext;
import org.springframework.expression.ExpressionParser;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;

/**
 * Exécute une route {@link PlatformAction} et écrit sa ligne de journal dans la même transaction :
 * l'action et sa trace sont validées ou annulées ensemble. Une action en erreur (exception ou
 * réponse autre que 2xx) ne laisse rien. Passe après {@code @PreAuthorize} : un appel refusé
 * n'entre pas ici.
 *
 * <p>Une expression en erreur fait échouer l'appel : une ligne incomplète passerait inaperçue.
 */
@Aspect
@Component
public class PlatformActionAspect {

    private final PlatformJournal journal;
    private final PlatformTransactionManager transactions;
    private final ExpressionParser parser = new SpelExpressionParser();
    private final ParameterNameDiscoverer names = new DefaultParameterNameDiscoverer();

    public PlatformActionAspect(PlatformJournal journal, PlatformTransactionManager transactions) {
        this.journal = journal;
        this.transactions = transactions;
    }

    @Around("@annotation(action)")
    public Object journaled(ProceedingJoinPoint call, PlatformAction action) throws Throwable {
        TransactionStatus tx = transactions.getTransaction(new DefaultTransactionDefinition());
        Object result;
        try {
            result = call.proceed();
            if (failed(result)) {
                transactions.rollback(tx);
                return result;
            }
            EvaluationContext context = context(call, result);
            journal.record(
                    action.value(),
                    text(action.org(), context),
                    text(action.target(), context),
                    text(action.reason(), context));
        } catch (Throwable e) {
            if (!tx.isCompleted()) {
                transactions.rollback(tx);
            }
            throw e;
        }
        transactions.commit(tx);
        return result;
    }

    private static boolean failed(Object result) {
        return result instanceof ResponseEntity<?> response
                && !response.getStatusCode().is2xxSuccessful();
    }

    private EvaluationContext context(ProceedingJoinPoint call, Object result) {
        MethodBasedEvaluationContext context =
                new MethodBasedEvaluationContext(
                        call.getTarget(),
                        ((MethodSignature) call.getSignature()).getMethod(),
                        call.getArgs(),
                        names);
        context.setVariable("result", result instanceof ResponseEntity<?> r ? r.getBody() : result);
        return context;
    }

    private String text(String expression, EvaluationContext context) {
        return expression.isEmpty()
                ? null
                : parser.parseExpression(expression).getValue(context, String.class);
    }
}
