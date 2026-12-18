package com.pms.process;

import com.pms.engine.core.OptionalInput;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** The fields a process rule takes as input, read from its input record so forms follow the rule without hand-made copies. */
final class RuleInputCatalog {

    enum InputType { NUMBER, INTEGER, TEXT, BOOLEAN, DATETIME, GROUP }

    /** One input field; {@code fields} holds a GROUP's row fields and is empty otherwise. */
    record InputField(String key, InputType type, boolean required, List<InputField> fields) { }

    private static final Map<Class<?>, InputType> SCALARS = Map.ofEntries(
            Map.entry(BigDecimal.class, InputType.NUMBER), Map.entry(double.class, InputType.NUMBER), Map.entry(Double.class, InputType.NUMBER),
            Map.entry(int.class, InputType.INTEGER), Map.entry(Integer.class, InputType.INTEGER),
            Map.entry(long.class, InputType.INTEGER), Map.entry(Long.class, InputType.INTEGER),
            Map.entry(String.class, InputType.TEXT),
            Map.entry(boolean.class, InputType.BOOLEAN), Map.entry(Boolean.class, InputType.BOOLEAN),
            Map.entry(Instant.class, InputType.DATETIME));

    private RuleInputCatalog() { }

    static List<InputField> of(Class<?> recordType) {
        if (!recordType.isRecord()) throw new IllegalStateException(recordType.getSimpleName() + " is not a record");
        List<InputField> out = new ArrayList<>();
        for (RecordComponent c : recordType.getRecordComponents()) {
            boolean required = c.getType().isPrimitive() || !c.isAnnotationPresent(OptionalInput.class);
            InputType scalar = SCALARS.get(c.getType());
            if (scalar != null) {
                out.add(new InputField(c.getName(), scalar, required, List.of()));
            } else if (c.getType() == List.class && rowRecord(c.getGenericType()) instanceof Class<?> row && row.isRecord()) {
                out.add(new InputField(c.getName(), InputType.GROUP, required, of(row)));
            } else {
                throw new IllegalStateException("Unsupported input type " + c.getGenericType().getTypeName() + " for "
                        + recordType.getSimpleName() + "." + c.getName());
            }
        }
        return List.copyOf(out);
    }

    private static Type rowRecord(Type listType) {
        return listType instanceof ParameterizedType p ? p.getActualTypeArguments()[0] : null;
    }
}
