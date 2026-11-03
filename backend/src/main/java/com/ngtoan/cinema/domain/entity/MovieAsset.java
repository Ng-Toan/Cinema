package com.ngtoan.cinema.domain.entity;
import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;
@Entity @Table(name="MovieAsset",schema="dbo") @Getter @NoArgsConstructor(access=AccessLevel.PROTECTED)
public class MovieAsset {
 @Id @Column(name="AssetKey",nullable=false,length=36,columnDefinition="varchar(36)") private String assetKey;
 @Column(name="OwnerAccountID",nullable=false,columnDefinition="bigint") private Long ownerAccountId;
 @Column(name="CreatedAt",nullable=false,columnDefinition="datetime2(3)") private LocalDateTime createdAt;
 public MovieAsset(String key,long owner,LocalDateTime now){assetKey=key;ownerAccountId=owner;createdAt=now;}
}
