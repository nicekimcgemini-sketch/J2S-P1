package com.j2s.attendance.repository;

import com.j2s.attendance.entity.Freelancer;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface FreelancerRepository extends JpaRepository<Freelancer, Long> {

    List<Freelancer> findAllByOrderByJoinedOnAscIdAsc();
}
