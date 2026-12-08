package com.s4cc.repo;

import com.s4cc.domain.AtcFinding;
import com.s4cc.domain.ModuleCode;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;

public interface AtcFindingRepository extends JpaRepository<AtcFinding, String> {
    List<AtcFinding> findByModuleOrderByPriorityAsc(ModuleCode module);
    List<AtcFinding> findByPriorityOrderByObjectNameAsc(int priority);
    long countByPriority(int priority);
    long countByAutoFixTrue();
    List<AtcFinding> findBySource(String source);
    boolean existsBySource(String source);

    @Query("select f from AtcFinding f where lower(f.objectName) like lower(concat('%', ?1, '%')) "
            + "or lower(f.checkText) like lower(concat('%', ?1, '%')) "
            + "or lower(f.ref) like lower(concat('%', ?1, '%')) order by f.priority asc")
    List<AtcFinding> search(String term);

    @Query("select f from AtcFinding f order by f.priority desc, f.objectName asc")
    List<AtcFinding> findAllOrdered(Pageable pageable);
}
