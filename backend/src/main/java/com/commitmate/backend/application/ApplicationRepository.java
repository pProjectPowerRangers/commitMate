package com.commitmate.backend.application;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

// 지원서 DB 조회 창구 (쿼리 명세서)
// - interface라서 구현 코드가 없다. 서버가 켜질 때 Spring Data JPA가 이 파일을 읽고
//   구현 클래스를 대신 만들어 준다 → SQL을 직접 쓰지 않아도 된다.
// - Application.java(엔티티) = 테이블 설계도, 이 파일 = 그 테이블에 보낼 쿼리 주문서
// - JpaRepository<Application, Long>: 상속만 해도 save, findById, delete 같은 기본 메서드가 생긴다.
//   Application은 다룰 엔티티, Long은 그 엔티티의 id 타입
public interface ApplicationRepository extends JpaRepository<Application, Long> {

    // 이 사용자가 이 프로젝트에 낸 지원서를 찾는다. 재지원·중복 지원 판단에 쓴다.
    // 메서드 이름이 곧 쿼리다. Spring이 이름을 쪼개서 SQL을 만든다:
    //   findBy → SELECT
    //   Project_Id → project 필드의 id (_는 "필드 안으로 들어가라")
    //   And ApplicantId → AND applicant_id = ?
    //   → SELECT * FROM application WHERE project_id = ? AND applicant_id = ?
    // 이름에 쓴 단어는 엔티티의 필드 이름이어야 한다. 틀리면 서버가 켜질 때 바로 에러가 난다.
    // (project_id, applicant_id) 유니크라 결과는 0개 아니면 1개 → Optional로 받는다
    Optional<Application> findByProject_IdAndApplicantId(Long projectId, Long applicantId);

    // C-3: 정원이 다 차서 모집을 마감할 때, 아직 검토 중(PENDING)인 지원서를 한꺼번에 거절하려고 찾는다
    //   → SELECT * FROM application WHERE project_id = ? AND status = ?
    // 이건 한 프로젝트에 PENDING이 여러 개일 수 있어서 Optional말고 List
    List<Application> findByProject_IdAndStatus(Long projectId, ApplicationStatus status);

    // ───────────────────────────────────────────────────────────────
    // [공부 메모] Optional vs List: 둘 다 "결과 없음"을 null 없이 돌려주는 그릇
    //
    // Optional<T> : 0개 또는 1개 (칸 하나짜리 상자)
    //   - "없음"이 의미 있는 사건일 때. 예) 지원서가 없으면 404
    //   - orElseThrow / map / orElseGet으로 "없을 때 처리"를 강제한다
    //   - 위 findByProject_IdAndApplicantId: (project, applicant) 유니크라 최대 1개 → Optional
    //
    // List<T> : 0개 이상 (바구니)
    //   - "없음"이 그냥 0개일 때. 예) PENDING이 없으면 거절할 게 없을 뿐, 에러 아님
    //   - 없으면 빈 리스트(null 아님) → forEach가 0번 돌고 size()는 0
    //   - 위 findByProject_IdAndStatus: PENDING이 여러 개일 수 있음 → List
    //
    // 왜 null로 안 돌려주나?
    //   null이면 쓰는 쪽이 if (x != null)을 깜빡할 때 NullPointerException.
    //   Spring Data JPA는 단건은 Optional, 여러 건은 빈 List로 돌려줘서 이걸 막는다.
    //
    // 반대로 쓰면?
    //   - 여러 건인데 Optional → 결과가 2개 이상이면 실행 중 IncorrectResultSizeDataAccessException
    //   - 단건인데 List → 에러는 안 나지만 매번 get(0)/isEmpty()로 꺼내야 하고 "최대 1개" 의도가 안 보임
    // ───────────────────────────────────────────────────────────────
}

