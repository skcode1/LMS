package com.example.demo.repository;

import com.example.demo.entity.Order;
import com.example.demo.entity.Order.Status;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

@Repository
public interface OrderRepository extends JpaRepository<Order, Long> {

    boolean existsByOrderReference(String orderReference);

    Page<Order> findByStatus(Status status, Pageable pageable);

    List<Order> findByStatus(Status status);

    long countByStatus(Status status);

    @Query("SELECT o FROM Order o WHERE LOWER(o.customer) LIKE LOWER(CONCAT('%', :keyword, '%')) "
           + "OR LOWER(o.location) LIKE LOWER(CONCAT('%', :keyword, '%')) "
           + "OR LOWER(o.orderReference) LIKE LOWER(CONCAT('%', :keyword, '%'))")
    Page<Order> searchByKeyword(@Param("keyword") String keyword, Pageable pageable);
}
