package com.nexaluvia.core.repository;

import java.util.List;

import org.springframework.data.repository.Repository;
import com.nexaluvia.core.entity.Category;

public interface CategoryRepository extends Repository<Category, Long> {

    List<Category> findAll();
}
