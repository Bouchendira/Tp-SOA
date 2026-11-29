package com.quincaillerie.gestion_equipement.util;

import com.quincaillerie.gestion_equipement.dto.PageResponseDTO;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.List;
import java.util.function.Function;

public final class PaginationUtils {

    public static final int DEFAULT_PAGE = 0;
    public static final int DEFAULT_SIZE = 20;
    public static final int MAX_SIZE = 100;

    private PaginationUtils() {
    }

    public static Pageable toPageable(Integer page, Integer size, Sort sort) {
        int safePage = (page == null || page < 0) ? DEFAULT_PAGE : page;
        int safeSize = (size == null || size <= 0) ? DEFAULT_SIZE : Math.min(size, MAX_SIZE);
        return sort == null ? PageRequest.of(safePage, safeSize) : PageRequest.of(safePage, safeSize, sort);
    }

    public static <E, D> PageResponseDTO<D> toPageResponse(Page<E> pageData, Function<E, D> mapper) {
        List<D> content = pageData.getContent().stream().map(mapper).toList();
        return new PageResponseDTO<>(
                content,
                pageData.getNumber(),
                pageData.getSize(),
                pageData.getTotalElements(),
                pageData.getTotalPages(),
                pageData.isLast()
        );
    }
}
