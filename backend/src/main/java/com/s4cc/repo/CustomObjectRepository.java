package com.s4cc.repo;

import com.s4cc.domain.CustomObject;
import com.s4cc.domain.ModuleCode;
import com.s4cc.domain.ObjStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CustomObjectRepository extends JpaRepository<CustomObject, String> {
    List<CustomObject> findByModule(ModuleCode module);
    long countByStatus(ObjStatus status);
    long countByModuleAndStatus(ModuleCode module, ObjStatus status);
    List<CustomObject> findByModuleOrderByName(ModuleCode module);
}
