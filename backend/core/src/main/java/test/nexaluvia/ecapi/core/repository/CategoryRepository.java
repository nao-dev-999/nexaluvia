package test.nexaluvia.ecapi.core.repository;

import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.transaction.annotation.Transactional;
import test.nexaluvia.ecapi.core.entity.Category;

public interface CategoryRepository extends Repository<Category, Long> {

    @Transactional(readOnly = true)
    @Query("""
            select new test.nexaluvia.ecapi.core.repository.CategoryRow(
                c.categoryId, c.parentId, c.name, c.sortNo, c.active, c.version)
            from Category c
            """)
    List<CategoryRow> findAllRows();
}
