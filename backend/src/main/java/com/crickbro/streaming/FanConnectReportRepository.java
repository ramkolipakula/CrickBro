package com.crickbro.streaming;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface FanConnectReportRepository extends JpaRepository<FanConnectReportEntity, UUID> {
}
