package com.ddd.infrastructure.repository.jpaRepository;

import com.ddd.infrastructure.entity.StudentProfileJpaEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface StudentProfileJpaRepository extends JpaRepository<StudentProfileJpaEntity, Long> {
    boolean existsByStudentId(String studentId);
    boolean existsByStudentIdIgnoreCase(String studentId);
    boolean existsByUserId(Long userId);

    @Query("SELECT s FROM StudentProfileJpaEntity s " +
            "JOIN FETCH s.user u " +
            "LEFT JOIN FETCH s.major m " +
            "LEFT JOIN FETCH m.school " +
            "WHERE u.email = :email")
    Optional<StudentProfileJpaEntity> findByEmail(String email);

    @Query("SELECT s FROM StudentProfileJpaEntity s " +
            "JOIN FETCH s.user u " +
            "LEFT JOIN FETCH s.major m " +
            "LEFT JOIN FETCH m.school " +
            "WHERE u.id = :userId")
    Optional<StudentProfileJpaEntity> findByUserId(Long userId);

    @Query("SELECT s FROM StudentProfileJpaEntity s " +
            "JOIN FETCH s.user u " +
            "LEFT JOIN FETCH s.major m " +
            "LEFT JOIN FETCH m.school " +
            "WHERE s.id = :id")
    Optional<StudentProfileJpaEntity> findByIdWithDetails(Long id);

    @EntityGraph(attributePaths = {"user", "major", "major.school"})
    @Query("SELECT s FROM StudentProfileJpaEntity s WHERE s.user.isActive = :isActive")
    Page<StudentProfileJpaEntity> findAllByIsActive(boolean isActive, Pageable pageable);
}
