package com.commitmate.backend.payment;

import com.commitmate.backend.payment.dto.PaymentConfirmResponse;
import com.commitmate.backend.payment.dto.PaymentHistoryResponse;
import com.commitmate.backend.payment.dto.PaymentOrderResponse;
import com.commitmate.backend.project.Project;
import com.commitmate.backend.project.ProjectService;
import com.commitmate.backend.project.ProjectStatus;
import com.commitmate.backend.project.dto.ProjectSummaryResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@Transactional(readOnly = true)
public class PaymentService {
    private static final String DELETED_PROJECT_TITLE = "삭제된 공고";
    private static final String TOSS_REDIRECT_CANCEL_CODE = "PAY_PROCESS_CANCELED"; // 모바일: 결제창에서 취소하면 failUrl로 받음
    private static final String TOSS_WINDOW_CLOSE_CODE = "USER_CANCEL"; // PC: 결제창을 닫으면 requestPayment()가 이 코드로 에러를 던짐
    private final PaymentRepository paymentRepository;
    private final ProjectService projectService;
    private final Clock clock;

    public PaymentService(PaymentRepository paymentRepository, ProjectService projectService, Clock clock) {
        this.paymentRepository = paymentRepository;
        this.projectService = projectService;
        this.clock = clock;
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

    @Transactional
    public boolean startConfirm(Long userId, String orderId, int amount) {
        Payment payment = getPayment(orderId);

        if (!payment.getPayerId().equals(userId)) {
            throw new PaymentException(PaymentErrorCode.NOT_ORDER_OWNER);
        }
        if (payment.getStatus() == PaymentStatus.DONE) {
            return false;
        }
        if (payment.getAmount() != amount) {
            throw new PaymentException(PaymentErrorCode.AMOUNT_MISMATCH);
        }

        // 결제창에 있는 사이에 마감됐으면 토스를 부르기 전에 막는다 (돈이 나가지 않음, 주문은 READY 그대로)
        if (projectService.getProject(payment.getProjectId()).getStatus() != ProjectStatus.RECRUITING) {
            throw new PaymentException(PaymentErrorCode.NOT_RECRUITING);
        }

        // "찾고 나서 바꾸기"는 동시 요청 둘 다 통과한다 → 조건부 UPDATE로 한 요청만 성공시킨다
        int updated = paymentRepository.changeStatus(orderId, PaymentStatus.READY, PaymentStatus.IN_PROGRESS);
        if (updated == 0) {
            throw new PaymentException(PaymentErrorCode.ALREADY_PROCESSED);
        }
        return true;
    }

    @Transactional
    public void complete(String orderId, String paymentKey, LocalDateTime approvedAt) {
        Payment payment = getPayment(orderId);
        payment.complete(paymentKey, approvedAt);
        projectService.extendBoost(payment.getProjectId(), LocalDateTime.now(clock), PaymentPolicy.BOOST_DAYS);
    }

    @Transactional
    public void markFailed(String orderId) {
        paymentRepository.changeStatus(orderId, PaymentStatus.IN_PROGRESS, PaymentStatus.FAILED);
    }

    @Transactional
    public void markCanceled(String orderId) {
        paymentRepository.changeStatus(orderId, PaymentStatus.IN_PROGRESS, PaymentStatus.CANCELED);
    }

    @Transactional
    public void recordFail(Long userId, String orderId, String tossCode) {
        Payment payment = getPayment(orderId);
        if (!payment.getPayerId().equals(userId)) {
            throw new PaymentException(PaymentErrorCode.NOT_ORDER_OWNER);
        }

        // 상수.equals(값) 순서라서 code가 null이어도 예외 없이 FAILED가 된다
        boolean canceled = TOSS_REDIRECT_CANCEL_CODE.equals(tossCode) || TOSS_WINDOW_CLOSE_CODE.equals(tossCode);
        PaymentStatus result = canceled ? PaymentStatus.CANCELED : PaymentStatus.FAILED;
        paymentRepository.changeStatus(orderId, PaymentStatus.READY, result);
    }

    public PaymentConfirmResponse getConfirmResult(String orderId) {
        Payment payment = getPayment(orderId);
        Project project = projectService.getProject(payment.getProjectId());
        return PaymentConfirmResponse.of(payment, project.getBoostedUntil());
    }

    /**
     * 마이페이지 결제 내역. 공고 제목은 "내 프로젝트"에서 한 번에 가져온다 (결제 건마다 조회하지 않음).
     */
    public List<PaymentHistoryResponse> getMyPayments(Long userId) {
        Map<Long, String> titles = projectService.getMyProjects(userId).stream()
                .collect(Collectors.toMap(ProjectSummaryResponse::id, ProjectSummaryResponse::title));

        return paymentRepository.findByPayerIdAndStatusNotOrderByIdDesc(userId, PaymentStatus.READY).stream()
                .map(payment -> PaymentHistoryResponse.of(payment,
                        titles.getOrDefault(payment.getProjectId(), DELETED_PROJECT_TITLE)))
                .toList();
    }

    private Payment getPayment(String orderId) {
        return paymentRepository.findByOrderId(orderId)
                .orElseThrow(() -> new PaymentException(PaymentErrorCode.PAYMENT_NOT_FOUND));
    }
}