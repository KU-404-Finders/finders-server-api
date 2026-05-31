package com.finders.domain.founditem.repository;

import com.finders.common.enums.ItemStatus;
import com.finders.domain.founditem.domain.FoundItem;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface FoundItemRepository extends JpaRepository<FoundItem, Long> {

    long countByUser_Id(Long userId);

    List<FoundItem> findByItemStatusOrderByCreatedAtDesc(ItemStatus itemStatus);

    List<FoundItem> findByItemStatusAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
            ItemStatus itemStatus,
            LocalDateTime createdAtFrom
    );

    @Query("SELECT fi.id FROM FoundItem fi WHERE fi.itemStatus = :itemStatus ORDER BY fi.createdAt DESC")
    List<Long> findSearchingIdsByItemStatus(@Param("itemStatus") ItemStatus itemStatus);

    @Query("SELECT fi.id FROM FoundItem fi JOIN fi.associatedBuildings ab "
            + "WHERE ab.buildingName = :buildingName AND fi.itemStatus = :itemStatus "
            + "ORDER BY fi.createdAt DESC")
    List<Long> findSearchingIdsByAssociatedBuildingName(
            @Param("buildingName") String buildingName,
            @Param("itemStatus") ItemStatus itemStatus
    );

    @Query("SELECT DISTINCT fi FROM FoundItem fi LEFT JOIN FETCH fi.associatedBuildings "
            + "WHERE fi.id IN :ids")
    List<FoundItem> findByIdInWithAssociatedBuildings(@Param("ids") Collection<Long> ids);

    @Query("SELECT fi FROM FoundItem fi LEFT JOIN FETCH fi.associatedBuildings WHERE fi.id = :id")
    Optional<FoundItem> findByIdWithAssociatedBuildings(@Param("id") Long id);

    @Query("SELECT DISTINCT fi FROM FoundItem fi LEFT JOIN FETCH fi.associatedBuildings "
            + "WHERE fi.user.id = :userId ORDER BY fi.createdAt DESC")
    List<FoundItem> findByUserIdWithAssociatedBuildingsOrderByCreatedAtDesc(@Param("userId") Long userId);
}
