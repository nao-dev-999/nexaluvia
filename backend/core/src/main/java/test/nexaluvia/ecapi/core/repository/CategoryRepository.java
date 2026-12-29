package test.nexaluvia.ecapi.core.repository;

import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.transaction.annotation.Transactional;
import test.nexaluvia.ecapi.core.entity.Category;

public interface CategoryRepository extends Repository<Category, Long> {

    List<Category> findAll();
}
