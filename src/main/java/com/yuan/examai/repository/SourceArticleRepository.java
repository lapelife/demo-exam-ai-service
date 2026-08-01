package com.yuan.examai.repository;

import com.yuan.examai.entity.SourceArticle;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SourceArticleRepository extends JpaRepository<SourceArticle, Long> {

    Page<SourceArticle> findAllByOrderByUpdateTimeDesc(Pageable pageable);

    Page<SourceArticle> findByTitleContainingIgnoreCaseOrderByUpdateTimeDesc(String title, Pageable pageable);
}
