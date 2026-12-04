package arquiteturafixture.application;

import org.springframework.context.ApplicationEventPublisher;

/** FIXTURE de violação: application usando ApplicationEventPublisher (deveria usar NotificadorOperacaoPort). */
public class UseCaseComPublisher {

    private final ApplicationEventPublisher publisher;

    public UseCaseComPublisher(ApplicationEventPublisher publisher) {
        this.publisher = publisher;
    }
}
