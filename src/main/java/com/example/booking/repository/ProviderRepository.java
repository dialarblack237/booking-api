package com.example.booking.repository;

import com.example.booking.domain.Provider;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProviderRepository extends JpaRepository<Provider, Long> {

    Page<Provider> findByActiveTrue(Pageable pageable);

    boolean existsByUserId(Long userId);
}
