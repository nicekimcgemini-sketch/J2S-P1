package com.j2s.attendance.repository;

import com.j2s.attendance.entity.CondolenceEvent;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CondolenceEventRepository extends JpaRepository<CondolenceEvent, Long> {

    List<CondolenceEvent> findByFreelancerIdOrderByOccurredOnDescIdDesc(Long freelancerId);

    void deleteByFreelancerId(Long freelancerId);
}
