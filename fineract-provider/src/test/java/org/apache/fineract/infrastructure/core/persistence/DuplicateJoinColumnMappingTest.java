/**
 * Licensed to the Apache Software Foundation (ASF) under one
 * or more contributor license agreements. See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership. The ASF licenses this file
 * to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License. You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied. See the License for the
 * specific language governing permissions and limitations
 * under the License.
 */
package org.apache.fineract.infrastructure.core.persistence;

import static org.junit.Assert.fail;

import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;

import org.junit.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;

/**
 * A unidirectional {@code @OneToMany @JoinColumn(name = "x")} writes column x from the parent's side. When the child
 * entity maps x as well (usually its {@code @ManyToOne} back to the parent), EclipseLink writes x from both sides: the
 * INSERT names the column twice ("Column 'calendar_id' specified twice") or binds it before the parent has its id.
 * The collection must be the inverse side instead: {@code @OneToMany(mappedBy = "parent")}.
 */
public class DuplicateJoinColumnMappingTest {

    /**
     * Self-referencing trees that work today: no duplicate-column error has been seen for them, and Group membership
     * (associateGroups/disassociateGroups) writes parent_id through the collection, so making these the inverse side
     * would change how members are attached. Do not add to this list; fix new mappings instead.
     */
    private static final Set<String> KNOWN = new TreeSet<>(Arrays.asList("GLAccount.children", "Office.children", "Group.groupMembers"));

    @Test
    public void noJoinColumnIsWrittenFromBothSides() throws Exception {
        final List<String> failures = new ArrayList<>();
        int checked = 0;
        for (final Class<?> entity : entities()) {
            for (final Field field : entity.getDeclaredFields()) {
                final OneToMany oneToMany = field.getAnnotation(OneToMany.class);
                final JoinColumn joinColumn = field.getAnnotation(JoinColumn.class);
                if (oneToMany == null || joinColumn == null || !oneToMany.mappedBy().isEmpty()) {
                    continue;
                }
                checked++;
                if (KNOWN.contains(entity.getSimpleName() + "." + field.getName())) {
                    continue;
                }
                final Class<?> child = oneToMany.targetEntity() != void.class ? oneToMany.targetEntity() : elementType(field);
                if (child != null && mappedColumns(child).contains(joinColumn.name().toLowerCase(Locale.ROOT))) {
                    failures.add(entity.getSimpleName() + "." + field.getName() + " and " + child.getSimpleName() + " both write "
                            + joinColumn.name());
                }
            }
        }
        if (!failures.isEmpty()) {
            fail(failures.size() + " of " + checked + " unidirectional @OneToMany join columns are also mapped by the child:\n"
                    + String.join("\n", failures));
        }
    }

    private static Set<String> mappedColumns(final Class<?> entity) {
        final Set<String> columns = new TreeSet<>();
        for (Class<?> type = entity; type != null && type != Object.class; type = type.getSuperclass()) {
            for (final Field field : type.getDeclaredFields()) {
                final JoinColumn joinColumn = field.getAnnotation(JoinColumn.class);
                if (joinColumn != null && (field.isAnnotationPresent(ManyToOne.class) || field.isAnnotationPresent(OneToOne.class))
                        && joinColumn.insertable()) {
                    columns.add(joinColumn.name().toLowerCase(Locale.ROOT));
                }
                final Column column = field.getAnnotation(Column.class);
                if (column != null && column.insertable()) {
                    columns.add(column.name().toLowerCase(Locale.ROOT));
                }
            }
        }
        return columns;
    }

    private static Class<?> elementType(final Field field) {
        final Type type = field.getGenericType();
        if (type instanceof ParameterizedType) {
            final Type[] arguments = ((ParameterizedType) type).getActualTypeArguments();
            final Type element = arguments[arguments.length - 1];
            if (element instanceof Class) { return (Class<?>) element; }
        }
        return null;
    }

    private static List<Class<?>> entities() throws ClassNotFoundException {
        final ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(Entity.class));
        final List<Class<?>> entities = new ArrayList<>();
        for (final BeanDefinition candidate : scanner.findCandidateComponents("org.apache.fineract")) {
            entities.add(Class.forName(candidate.getBeanClassName()));
        }
        return entities;
    }
}
