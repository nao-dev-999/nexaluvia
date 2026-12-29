package test.nexaluvia.ecapi.core.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import org.hibernate.annotations.SQLRestriction;

@Getter
@Entity
@Table(schema = "ec", name = "categories")
@SQLRestriction("deleted_at IS NULL")
public class Category extends AuditedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "category_id")
    private Long categoryId;

    @Column(name = "parent_id")
    private Long parentId;

    @Column(name = "name", length = 60, nullable = false)
    private String name;

    @Column(name = "sort_no", nullable = false)
    private int sortNo;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    protected Category() {
    }
}
