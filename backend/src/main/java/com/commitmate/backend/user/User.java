package com.commitmate.backend.user;

import com.commitmate.backend.common.BaseEntity;
import com.commitmate.backend.common.ProjectField;
import com.commitmate.backend.matching.TimeSlot;
import com.commitmate.backend.skill.Skill;
import com.commitmate.backend.skill.SkillCategory;
import jakarta.persistence.*;
import lombok.Getter;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.DynamicUpdate;

import java.math.BigDecimal;
import java.util.*;

// 가입할 때는 이메일·비밀번호·이름만 받고, 나머지는 프로필 편집에서 채운다
// @DynamicUpdate: 저장할 때 바뀐 칸만 UPDATE한다 (B-8, #120 리뷰).
// 기본은 모든 칸을 UPDATE해서, 프로필 수정 중에 평가가 들어오면 프로필 저장이 옛 온도·평가 수로 덮어썼다.
// 온도·평가 수는 UserRepository.addTemperature만 바꾼다
@Entity
@DynamicUpdate
@Table(name = "users")
@Getter
public class User extends BaseEntity { // BaseEntity를 상속하면 created_at이 자동으로 채워진다

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 100)
    private String email;

    @Column(nullable = false)
    private String password;

    @Column(nullable = false, length = 30)
    private String name;

    // 아래는 프로필 편집에서 채우는 값 (가입 직후에는 비어 있음)

    @Column(length = 50) // 학과
    private String major;

    private Integer grade; // 학년 (비어 있을 수 있어서 int가 아니라 Integer)

    @Column(length = 200) // 한 줄 소개
    private String intro;

    @Column(length = 200) // GitHub 주소
    private String githubUrl;

    // 아래 세 칸은 12/19 사용자 테스트 반영: 팀장이 "실력 숫자" 말고도 작업 이력과 협업 방식을 보고 고를 수 있게 한다

    @Column(length = 200) // 포트폴리오 주소 (노션·블로그 등). 작업 이력은 링크로만 받아서 따로 표를 만들지 않는다
    private String portfolioUrl;

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private CollabGoal collabGoal; // 팀 프로젝트 목표 (학점·완주 / 포트폴리오 / 수상). 비어 있을 수 있음

    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private MeetingStyle meetingStyle; // 선호 회의 방식 (대면 / 비대면 / 둘 다). 비어 있을 수 있음

    @Enumerated(EnumType.STRING) // DB에 숫자가 아니라 "BACKEND"처럼 이름으로 저장
    @Column(length = 20)
    private SkillCategory preferredRole; // 희망 역할

    private Integer weeklyHours; // 주당 가능 시간 1~40 (가입 직후엔 비어 있음)

    // 선호 시간대 여러 개 → user_time_slot 이라는 별도 표에 저장
    @ElementCollection
    @CollectionTable(name = "user_time_slot", joinColumns = @JoinColumn(name = "user_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "time_slot", length = 20)
    private Set<TimeSlot> timeSlots = new HashSet<>();

    // 관심 분야 여러 개 → user_interest 라는 별도 표에 저장
    @ElementCollection
    @CollectionTable(name = "user_interest", joinColumns = @JoinColumn(name = "user_id"))
    @Enumerated(EnumType.STRING)
    @Column(name = "interest", length = 20)
    private Set<ProjectField> interests = new HashSet<>();

    // 협업 온도 (B-8, 상세 설계 4장). 모두 36.5에서 시작하고 0~99 사이에서 오르내린다.
    // 자바에서 고치지 않고 UserRepository.addTemperature가 DB에서 더한다 (동시에 평가가 들어와도 안 덮어쓰게) → 수정 메서드 없음
    // @ColumnDefault: 이미 회원이 있는 DB에 칼럼이 추가될 때(ddl-auto: update) 기존 행도 36.5로 채워지게 한다
    @ColumnDefault("36.5")
    @Column(nullable = false, precision = 3, scale = 1)
    private BigDecimal temperature = new BigDecimal("36.5");

    // 받은 평가 수. 3건 미만이면 프로필에 "아직 협업 기록이 적어요"를 붙인다. 온도와 같은 UPDATE에서 +1
    @ColumnDefault("0")
    @Column(name = "review_count", nullable = false)
    private int reviewCount;

    // 보유 기술 목록. User를 저장하면 UserSkill도 같이 저장된다(cascade)
    // 목록에서 빼면 DB에서도 지워진다(orphanRemoval)
    @OneToMany(mappedBy = "user", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<UserSkill> skills = new ArrayList<>();

    protected User() {
    }

    public User(String email, String password, String name) {
        this.email = email; // 이메일
        this.password = password; // 암호화된 비밀번호
        this.name = name; // 이름
    }

    public void addSkill(Skill skill, int level) {
        for (UserSkill existing : skills) {
            if (isSameSkill(existing.getSkill(), skill)) { // 객체가 달라도 id가 같으면 같은 기술
                throw new UserException(UserErrorCode.DUPLICATE_SKILL); // 저장 전에 막음
            }
        }
        skills.add(new UserSkill(this, skill, level));
    }

    private static boolean isSameSkill(Skill a, Skill b){
        if (a == b){
            return true;
        }
        return a.getId() != null && a.getId().equals(b.getId());
    }

    // 프로필 완성 여부: 매칭 점수 계산에 꼭 필요한 3가지가 다 있으면 true
    public boolean isProfileComplete() {
        return !skills.isEmpty() // 기술이 1개 이상 있고
                && weeklyHours != null // 주당 가능 시간이 입력돼 있고
                && !timeSlots.isEmpty(); // 시간대가 1개 이상 있으면 완성
    }


    // 프로필 기본 정보 수정 (기술 말고 나머지 전부). 편집 화면이 값을 통째로 보내니까 전부 덮어쓴다
    public void updateProfile(String major, Integer grade, String intro, String githubUrl,
                              SkillCategory preferredRole, int weeklyHours,
                              Set<TimeSlot> timeSlots, Set<ProjectField> interests) {
        this.major = major; // 학과
        this.grade = grade; // 학년
        this.intro = intro; // 소개
        this.githubUrl = githubUrl; // GitHub
        this.preferredRole = preferredRole; // 희망 역할
        this.weeklyHours = weeklyHours; // 주당 시간
        this.timeSlots.clear(); // 시간대는 값 모음이라 비우고
        this.timeSlots.addAll(timeSlots); // 새 값으로 채운다 (유니크 제약이 없어서 지웠다 넣어도 괜찮다)
        this.interests.clear(); // 관심 분야도 비우고
        this.interests.addAll(interests); // 새 값으로 채운다
    }

    // 협업 방식 칸 수정. updateProfile과 따로 둔 이유: 기존 호출부(테스트·시드)를 건드리지 않고 칸만 늘리려고
    public void updateCollaboration(String portfolioUrl, CollabGoal collabGoal, MeetingStyle meetingStyle) {
        this.portfolioUrl = portfolioUrl; // 포트폴리오 주소
        this.collabGoal = collabGoal; // 목표
        this.meetingStyle = meetingStyle; // 회의 방식
    }

    /**
     * 보유 기술을 요청 내용으로 맞춘다. "전부 지우고 다시 넣기"를 하지 않는 이유:
     * JPA는 INSERT를 DELETE보다 먼저 실행해서, 같은 기술을 지웠다 넣으면 유니크 제약 에러가 난다.
     * 그래서 ① 빠진 기술만 지우고 ② 남은 기술은 레벨만 바꾸고 ③ 새 기술만 추가한다.
     *
     * @param newLevels 기술 → 레벨. 같은 트랜잭션에서 꺼낸 Skill이라 같은 기술은 같은 객체다 (그래서 키로 쓸 수 있다)
     */
    public void changeSkills(Map<Skill, Integer> newLevels) {
        // ① 요청에 없는 기술은 목록에서 뺀다 → orphanRemoval이 DB에서도 DELETE
        skills.removeIf(existing -> !newLevels.containsKey(existing.getSkill()));

        for (Map.Entry<Skill, Integer> entry : newLevels.entrySet()) { // 요청한 기술을 하나씩 보면서
            UserSkill found = null; // 이미 가진 기술인지 찾을 변수
            for (UserSkill existing : skills) { // 지금 가진 기술 중에
                if (existing.getSkill() == entry.getKey()) { // 같은 기술이 있으면
                    found = existing; // 찾았다
                    break; // 더 볼 필요 없음
                }
            }
            if (found != null) { // ② 이미 있으면
                found.changeLevel(entry.getValue()); // 레벨만 바꾼다 → UPDATE (레벨이 같으면 아무 SQL도 안 나감)
            } else { // ③ 없으면
                addSkill(entry.getKey(), entry.getValue()); // 새로 추가 → INSERT
            }
        }
    }
}