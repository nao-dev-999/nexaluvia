package test.nexaluvia.ecapi.api.validation;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import org.springframework.validation.FieldError;
import org.springframework.validation.ObjectError;
import test.nexaluvia.ecapi.api.exception.ApiErrorResponse.FieldViolation;

/** Deterministic IF-order field aggregation. Never returns rejected values or raw messages. */
public final class ValidationFieldErrors {
    private static final Pattern NAME = Pattern.compile("[A-Za-z][A-Za-z0-9]*(?:\\[[0-9]+\\]|\\.[A-Za-z][A-Za-z0-9]*)*");
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z][A-Za-z0-9]*|\\[([0-9]+)\\]");

    private ValidationFieldErrors() {}

    public static List<FieldViolation> collect(Class<?> dto, List<? extends ObjectError> errors) {
        Map<String, List<Candidate>> groups = new LinkedHashMap<>();
        for (ObjectError error : errors) {
            if (!(error instanceof FieldError field)) {
                throw new IllegalStateException("Validation errors must name a request field");
            }
            String name = field.getField();
            if (!validName(name)) throw new IllegalStateException("Invalid validation field path");
            Path path = resolve(dto, name);
            String code = field.isBindingFailure() ? ValidationCode.forType(path.type()) : field.getDefaultMessage();
            if (field.isBindingFailure() && code == null) {
                // Missing/unreadable binding with no defined field code uses the envelope only.
                continue;
            }
            if (!ValidationCode.contains(code)) throw new IllegalStateException("Undefined validation code");
            groups.computeIfAbsent(name, key -> new ArrayList<>()).add(new Candidate(name, code, path, field.isBindingFailure()));
        }
        List<Candidate> selected = new ArrayList<>();
        for (List<Candidate> group : groups.values()) {
            var binding = group.stream().filter(Candidate::binding).findFirst();
            if (binding.isPresent()) {
                selected.add(binding.get());
                continue;
            }
            var codes = group.stream().map(Candidate::code).distinct().toList();
            if (codes.size() == 1) {
                selected.add(group.getFirst());
                continue;
            }
            var order = group.getFirst().path().order();
            if (order == null || !Arrays.asList(order.value()).containsAll(codes)) {
                throw new IllegalStateException("Multiple field checks require explicit IF validation order");
            }
            selected.add(group.stream().min(java.util.Comparator.comparingInt(c ->
                    Arrays.asList(order.value()).indexOf(c.code()))).orElseThrow());
        }
        selected.sort((a, b) -> compare(a.path().positions(), b.path().positions()));
        return selected.stream().map(c -> new FieldViolation(c.name(), c.code())).toList();
    }

    public static boolean validName(String name) {
        return name != null && name.length() <= 100 && NAME.matcher(name).matches();
    }

    private static int compare(List<Integer> a, List<Integer> b) {
        for (int i = 0; i < Math.min(a.size(), b.size()); i++) {
            int c = Integer.compare(a.get(i), b.get(i));
            if (c != 0) return c;
        }
        return Integer.compare(a.size(), b.size());
    }

    private static Path resolve(Class<?> dto, String name) {
        Type type = dto;
        ValidationOrder order = null;
        List<Integer> positions = new ArrayList<>();
        var matcher = TOKEN.matcher(name);
        while (matcher.find()) {
            if (matcher.group(1) != null) {
                positions.add(Integer.parseInt(matcher.group(1)));
                if (type instanceof ParameterizedType parameterized) {
                    type = parameterized.getActualTypeArguments()[0];
                } else if (type instanceof Class<?> cls && cls.isArray()) {
                    type = cls.getComponentType();
                } else {
                    throw new IllegalStateException("Unsupported indexed DTO field");
                }
                continue;
            }
            Class<?> raw = rawType(type);
            RecordComponent[] components = raw.getRecordComponents();
            if (components == null) throw new IllegalStateException("Request DTO must be a record");
            int index = -1;
            for (int i = 0; i < components.length; i++) {
                if (components[i].getName().equals(matcher.group())) {
                    index = i;
                    break;
                }
            }
            if (index < 0) throw new IllegalStateException("Unknown DTO field");
            positions.add(index);
            var component = components[index];
            type = component.getGenericType();
            order = component.getAnnotation(ValidationOrder.class);
        }
        return new Path(rawType(type), order, positions);
    }

    private static Class<?> rawType(Type type) {
        if (type instanceof Class<?> cls) return cls;
        if (type instanceof ParameterizedType pt && pt.getRawType() instanceof Class<?> cls) return cls;
        throw new IllegalStateException("Unsupported DTO type");
    }

    private record Path(Class<?> type, ValidationOrder order, List<Integer> positions) {}
    private record Candidate(String name, String code, Path path, boolean binding) {}
}
