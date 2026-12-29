package com.nexaluvia.core.service.search;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.nexaluvia.core.client.search.ProductSearchDocument;
import com.nexaluvia.core.client.search.SearchIndexClient;
import com.nexaluvia.core.client.search.SearchIndexException;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;

class ProductSearchRebuilderTest {
    private static final Instant AT = Instant.parse("2026-12-30T00:00:00Z");
    private static final String NEXT = "products_20261230090000";
    private static final String PREVIOUS = "products_20261229090000";
    private static final String OLD = "products_20261228090000";

    @Test
    void projectsOnlyPublishedProductsAndSellingSkus() {
        var product = new ProductSearchSource.Product(1, true, "ABC", "シャツ", "綿", AT,
                List.of(new ProductSearchSource.Category(1, "衣類"), new ProductSearchSource.Category(2, "シャツ")),
                List.of(new ProductSearchSource.Sku("A", "白", "M", true, 2000, 3, 2),
                        new ProductSearchSource.Sku("B", "白", "L", true, 1500, 0, 0),
                        new ProductSearchSource.Sku("C", "黒", "S", false, 100, 100, 0)),
                List.of(new ProductSearchSource.Image(2, "second"), new ProductSearchSource.Image(1, "first")));
        var document = ProductSearchProjector.project(product).orElseThrow();
        assertEquals(1500, document.amount());
        assertTrue(document.available());
        assertEquals(List.of("A", "B"), document.skuCodes());
        assertEquals(List.of("白"), document.colors());
        assertEquals(List.of("M", "L"), document.sizes());
        assertEquals(List.of(1L, 2L), document.categoryIds());
        assertEquals("first", document.imageKey());
        assertTrue(ProductSearchProjector.project(new ProductSearchSource.Product(2, false, "B", "B", null,
                AT, product.categories(), product.skus(), List.of())).isEmpty());
        assertTrue(ProductSearchProjector.project(new ProductSearchSource.Product(3, true, "B", "B", null,
                AT, List.of(), List.of(new ProductSearchSource.Sku("X", null, null, true, null, 2, 0)),
                List.of())).isEmpty());
    }

    @Test
    void pagesByKeyAndKeepsPreviousAndAliasedGenerations() {
        SearchIndexClient client = mock(SearchIndexClient.class);
        when(client.currentIndex()).thenReturn(Optional.of(PREVIOUS));
        when(client.count(PREVIOUS)).thenReturn(1000L);
        when(client.refreshCount(NEXT)).thenReturn(1001L);
        when(client.generations()).thenReturn(List.of(
                new SearchIndexClient.Generation(OLD, Set.of()),
                new SearchIndexClient.Generation(PREVIOUS, Set.of()),
                new SearchIndexClient.Generation("products_20261227090000", Set.of("other")),
                new SearchIndexClient.Generation(NEXT, Set.of("products"))));
        ProductSearchSource source = (cursor, limit, at) -> {
            assertEquals(1000, limit);
            assertEquals(AT, at);
            return LongStream.rangeClosed(cursor + 1, Math.min(cursor + limit, 1001))
                    .mapToObj(ProductSearchRebuilderTest::product).toList();
        };
        var result = new ProductSearchRebuilder(client, source).rebuild(AT, AT);
        assertEquals(1001, result.count());
        var order = inOrder(client);
        order.verify(client).create(NEXT);
        order.verify(client).write(eq(NEXT), argThat(list -> list.size() == 1000));
        order.verify(client).write(eq(NEXT), argThat(list -> list.size() == 1));
        order.verify(client).refreshCount(NEXT);
        order.verify(client).switchAlias(Optional.of(PREVIOUS), NEXT);
        order.verify(client).delete(OLD);
        verify(client, never()).delete(PREVIOUS);
        verify(client, never()).delete("products_20261227090000");
    }

    @Test
    void exactlyNinetyPercentRejectsAndDeletesOnlyNewGeneration() {
        SearchIndexClient client = mock(SearchIndexClient.class);
        when(client.currentIndex()).thenReturn(Optional.of(PREVIOUS));
        when(client.count(PREVIOUS)).thenReturn(10L);
        when(client.refreshCount(NEXT)).thenReturn(9L);
        when(client.generations()).thenReturn(List.of(new SearchIndexClient.Generation(NEXT, Set.of())));
        ProductSearchSource source = (cursor, limit, at) -> cursor == 0
                ? LongStream.rangeClosed(1, 9).mapToObj(ProductSearchRebuilderTest::product).toList() : List.of();
        var failure = assertThrows(SearchBuildException.class,
                () -> new ProductSearchRebuilder(client, source).rebuild(AT, AT));
        assertEquals("B0501", failure.getCode());
        verify(client, never()).switchAlias(any(), anyString());
        verify(client).delete(NEXT);
    }

    @Test
    void retriesSameDocumentsThreeTimesAndDoesNotSwitchWhenExhausted() {
        SearchIndexClient client = mock(SearchIndexClient.class);
        when(client.currentIndex()).thenReturn(Optional.empty());
        when(client.generations()).thenReturn(List.of(new SearchIndexClient.Generation(NEXT, Set.of())));
        doThrow(new SearchIndexException("busy", true)).when(client).write(eq(NEXT), anyList());
        AtomicInteger sleeps = new AtomicInteger();
        ProductSearchSource source = (cursor, limit, at) -> cursor == 0 ? List.of(product(1)) : List.of();
        var rebuilder = new ProductSearchRebuilder(client, source, delay -> {
            assertEquals(Duration.ofSeconds(30), delay);
            sleeps.incrementAndGet();
        });
        var failure = assertThrows(SearchBuildException.class, () -> rebuilder.rebuild(AT, AT));
        assertEquals("B0502", failure.getCode());
        assertEquals(3, sleeps.get());
        List<ProductSearchDocument> expected = List.of(ProductSearchProjector.project(product(1)).orElseThrow());
        verify(client, times(4)).write(NEXT, expected);
        verify(client, never()).switchAlias(any(), anyString());
        verify(client).delete(NEXT);
    }

    @Test
    void uncertainSwitchDoesNotDeleteAndFirstEmptyBuildIsAllowed() {
        SearchIndexClient client = mock(SearchIndexClient.class);
        when(client.currentIndex()).thenReturn(Optional.empty());
        ProductSearchSource empty = (cursor, limit, at) -> List.of();
        var rebuilder = new ProductSearchRebuilder(client, empty);
        assertEquals(0, rebuilder.rebuild(AT, AT).count());
        doThrow(new SearchIndexException("timeout", true)).when(client).switchAlias(Optional.empty(), NEXT);
        assertEquals("B0502", assertThrows(SearchBuildException.class, () -> rebuilder.rebuild(AT, AT)).getCode());
        verify(client, never()).delete(anyString());
    }

    private static ProductSearchSource.Product product(long id) {
        return new ProductSearchSource.Product(id, true, "P" + id, "商品", null, AT, List.of(),
                List.of(new ProductSearchSource.Sku("S" + id, "白", "M", true, 1000, 1, 0)), List.of());
    }
}
