package com.medical.management.payments.repository;

import com.medical.management.payments.entity.Payment;
import com.medical.management.payments.entity.PaymentStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

@Repository
public interface PaymentRepository extends JpaRepository<Payment, Long> {

    @Query("SELECT p FROM Payment p " +
           "LEFT JOIN FETCH p.user u " +
           "LEFT JOIN FETCH u.role " +
           "LEFT JOIN FETCH p.treatmentStage ts " +
           "LEFT JOIN FETCH ts.treatmentRoute " +
           "WHERE p.id = :id")
    Optional<Payment> findByIdWithDetails(@Param("id") Long id);

    @Query("SELECT p FROM Payment p " +
           "LEFT JOIN FETCH p.user u " +
           "LEFT JOIN FETCH u.role " +
           "LEFT JOIN FETCH p.treatmentStage ts " +
           "LEFT JOIN FETCH ts.treatmentRoute " +
           "WHERE ts.id = :treatmentStageId " +
           "ORDER BY p.id DESC")
    List<Payment> findAllByTreatmentStageIdOrderByIdDesc(@Param("treatmentStageId") Long treatmentStageId);

    boolean existsByTreatmentStageId(Long treatmentStageId);

    @Query("SELECT p FROM Payment p " +
           "LEFT JOIN FETCH p.user u " +
           "LEFT JOIN FETCH u.role " +
           "JOIN FETCH p.treatmentStage ts " +
           "JOIN FETCH ts.treatmentRoute tr " +
           "WHERE tr.id = :routeId")
    List<Payment> findByRouteId(@Param("routeId") Long routeId);

    @Query(value = "SELECT p FROM Payment p " +
           "LEFT JOIN FETCH p.user u " +
           "LEFT JOIN FETCH u.role " +
           "LEFT JOIN FETCH p.treatmentStage ts " +
           "LEFT JOIN FETCH ts.treatmentRoute " +
           "WHERE u.id = :userId",
           countQuery = "SELECT count(p) FROM Payment p WHERE p.user.id = :userId")
    Page<Payment> findByUserId(@Param("userId") Long userId, Pageable pageable);

    @Query(value = "SELECT p FROM Payment p " +
           "LEFT JOIN FETCH p.user u " +
           "LEFT JOIN FETCH u.role " +
           "LEFT JOIN FETCH p.treatmentStage ts " +
           "LEFT JOIN FETCH ts.treatmentRoute",
           countQuery = "SELECT count(p) FROM Payment p")
    Page<Payment> findAllWithDetails(Pageable pageable);

    @Query(value = "SELECT p FROM Payment p " +
           "LEFT JOIN FETCH p.user u " +
           "LEFT JOIN FETCH u.role " +
           "LEFT JOIN FETCH p.treatmentStage ts " +
           "LEFT JOIN FETCH ts.treatmentRoute " +
           "WHERE p.status = :status",
           countQuery = "SELECT count(p) FROM Payment p WHERE p.status = :status")
    Page<Payment> findByStatusWithDetails(@Param("status") PaymentStatus status, Pageable pageable);

    @Query(value = "SELECT p FROM Payment p " +
           "LEFT JOIN FETCH p.user u " +
           "LEFT JOIN FETCH u.role " +
           "LEFT JOIN FETCH p.treatmentStage ts " +
           "LEFT JOIN FETCH ts.treatmentRoute " +
           "WHERE u.id = :userId AND p.status = :status",
           countQuery = "SELECT count(p) FROM Payment p WHERE p.user.id = :userId AND p.status = :status")
    Page<Payment> findByUserIdAndStatusWithDetails(
            @Param("userId") Long userId,
            @Param("status") PaymentStatus status,
            Pageable pageable);
}
