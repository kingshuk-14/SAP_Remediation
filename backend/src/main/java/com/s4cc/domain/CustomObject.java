package com.s4cc.domain;

import jakarta.persistence.*;

@Entity
@Table(name = "custom_object", indexes = @Index(name = "idx_obj_module", columnList = "module"))
public class CustomObject {

    @Id
    private String id;

    @Column(nullable = false)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private ModuleCode module;

    @Column(length = 12)
    private String type;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private ObjStatus status;

    @Column(length = 120)
    private String description;

    public CustomObject() {
    }

    public CustomObject(String id, String name, ModuleCode module, String type, ObjStatus status, String description) {
        this.id = id;
        this.name = name;
        this.module = module;
        this.type = type;
        this.status = status;
        this.description = description;
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public ModuleCode getModule() { return module; }
    public void setModule(ModuleCode module) { this.module = module; }
    public String getType() { return type; }
    public void setType(String type) { this.type = type; }
    public ObjStatus getStatus() { return status; }
    public void setStatus(ObjStatus status) { this.status = status; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
}
