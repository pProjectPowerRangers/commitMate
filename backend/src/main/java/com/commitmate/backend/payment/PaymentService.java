package com.commitmate.backend.payment;

import com.commitmate.backend.payment.dto.PaymentOrderResponse;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectService;
import com.commitmate.backend.project.ProjectStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final ProjectService projectService;

    public PaymentService(PaymentRepository paymentRepository, ProjectService projectService) {
        this.paymentRepository = paymentRepository;
        this.projectService = projectService;
    }

    /**
     * 상단 노출 주문을 READY로 만든다. 팀장만, 모집 중인 공고만 가능하다.
     */
    @Transactional
    public PaymentOrderResponse createOrder(Long userId, Long projectId) {
        Project project = projectService.getProject(projectId);

        if (!project.isLeader(userId)) {
            throw new PaymentException(PaymentErrorCode.NOT_PROJECT_LEADER);
        }
        if (project.getStatus() != ProjectStatus.RECRUITING) {
            throw new PaymentException(PaymentErrorCode.NOT_RECRUITING);
        }

        Payment payment = paymentRepository.save(new Payment(projectId, userId, PaymentPolicy.BOOST_PRICE));
        return PaymentOrderResponse.from(payment);
    }
}