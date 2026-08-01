package com.yuan.examai.repository;

import com.yuan.examai.entity.GenerateTask;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface GenerateTaskRepository extends JpaRepository<GenerateTask, Long> {

    Page<GenerateTask> findAllByOrderByCreateTimeDesc(Pageable pageable);
}
