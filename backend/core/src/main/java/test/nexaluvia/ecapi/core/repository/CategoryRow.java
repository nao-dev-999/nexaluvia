package test.nexaluvia.ecapi.core.repository;

/** Read projection; no audit metadata is exposed to callers. */
public record CategoryRow(long categoryId, Long parentId, String name, int sortNo,
        boolean active, int version) {
}
