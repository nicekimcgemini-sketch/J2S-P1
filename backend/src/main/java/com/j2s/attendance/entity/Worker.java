package com.j2s.attendance.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(name = "workers")
@Getter @Setter @NoArgsConstructor @AllArgsConstructor @Builder
public class Worker {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, unique = true)
    private String employeeNo;

    /**
     * 입사일. 작업자는 모바일에서 자가 등록하므로 처음에는 비어 있고, 관리자가 휴가관리 화면에서 채운다.
     * 비어 있으면 월차·여름휴가 부여 대상이 아니다.
     */
    @Column(name = "joined_on")
    private LocalDate joinedOn;

    /** 퇴사일. null 이면 재직 중. 퇴사일 당일까지는 휴가를 쓸 수 있고 다음 날부터 소멸한다. */
    @Column(name = "resigned_on")
    private LocalDate resignedOn;

    @JsonIgnore
    @OneToMany(mappedBy = "worker", cascade = CascadeType.ALL)
    private List<Device> devices = new ArrayList<>();

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }

    /** 휴가 계산 대상인지 — 입사일이 입력돼 있어야 한다 */
    public boolean hasLeaveProfile() {
        return joinedOn != null;
    }

    /** date 에 재직 중인지 (입사일·퇴사일 당일 포함). 입사일이 없으면 false */
    public boolean isEmployedOn(LocalDate date) {
        if (joinedOn == null || date.isBefore(joinedOn)) {
            return false;
        }
        return resignedOn == null || !date.isAfter(resignedOn);
    }
}
