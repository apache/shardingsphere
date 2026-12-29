/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.apache.shardingsphere.infra.binder.context.segment.select.projection;

import org.apache.shardingsphere.database.connector.core.type.DatabaseType;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.impl.AggregationDistinctProjection;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.impl.AggregationProjection;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.impl.ColumnProjection;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.impl.DerivedProjection;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.impl.ExpressionProjection;
import org.apache.shardingsphere.infra.binder.context.segment.select.projection.impl.ShorthandProjection;
import org.apache.shardingsphere.sql.parser.statement.core.enums.AggregationType;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.AggregationProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.item.ExpressionProjectionSegment;
import org.apache.shardingsphere.sql.parser.statement.core.segment.dml.order.item.ColumnOrderByItemSegment;
import org.apache.shardingsphere.sql.parser.statement.core.value.identifier.IdentifierValue;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Optional;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ProjectionsContextTest {
    
    @Test
    void assertIsUnqualifiedShorthandProjectionWithEmptyItems() {
        ProjectionsContext projectionsContext = new ProjectionsContext(0, 0, true, Collections.emptySet());
        assertFalse(projectionsContext.isUnqualifiedShorthandProjection());
    }
    
    @Test
    void assertIsUnqualifiedShorthandProjectionWithWrongProjection() {
        ProjectionsContext projectionsContext = new ProjectionsContext(0, 0, true, Collections.singleton(getColumnProjection()));
        assertFalse(projectionsContext.isUnqualifiedShorthandProjection());
    }
    
    @Test
    void assertIsUnqualifiedShorthandProjectionWithWrongShortProjection() {
        ProjectionsContext projectionsContext = new ProjectionsContext(0, 0, true, Collections.singleton(getShorthandProjection()));
        assertFalse(projectionsContext.isUnqualifiedShorthandProjection());
    }
    
    private ShorthandProjection getShorthandProjection() {
        return new ShorthandProjection(new IdentifierValue("table"), Collections.emptyList());
    }
    
    @Test
    void assertIsUnqualifiedShorthandProjection() {
        Projection projection = new ShorthandProjection(null, Collections.emptyList());
        ProjectionsContext projectionsContext = new ProjectionsContext(0, 0, true, Collections.singleton(projection));
        assertTrue(projectionsContext.isUnqualifiedShorthandProjection());
    }
    
    @Test
    void assertFindAliasWithOutAlias() {
        ProjectionsContext projectionsContext = new ProjectionsContext(0, 0, true, Collections.emptyList());
        assertFalse(projectionsContext.findAlias("").isPresent());
    }
    
    @Test
    void assertFindAlias() {
        Projection projection = getColumnProjectionWithAlias();
        ProjectionsContext projectionsContext = new ProjectionsContext(0, 0, true, Collections.singleton(projection));
        assertTrue(projectionsContext.findAlias(projection.getExpression()).isPresent());
    }
    
    private ColumnProjection getColumnProjectionWithAlias() {
        return new ColumnProjection("table", "name", "n", mock(DatabaseType.class));
    }
    
    @Test
    void assertFindProjectionIndex() {
        Projection projection = getColumnProjection();
        ProjectionsContext projectionsContext = new ProjectionsContext(0, 0, true, Collections.singleton(projection));
        Optional<Integer> actual = projectionsContext.findProjectionIndex(projection.getExpression());
        assertTrue(actual.isPresent());
        assertThat(actual.get(), is(1));
    }
    
    @Test
    void assertFindProjectionIndexInsideShorthandProjection() {
        assertThat(createProjectionsContextWithShorthandProjection().findProjectionIndex("foo_tbl.bar_col"), is(Optional.of(2)));
    }
    
    private ProjectionsContext createProjectionsContextWithShorthandProjection() {
        Collection<Projection> actualColumns = Arrays.asList(createColumnProjection("foo_tbl", "foo_col"), createColumnProjection("foo_tbl", "bar_col"));
        return new ProjectionsContext(0, 0, false, Arrays.asList(new ShorthandProjection(new IdentifierValue("foo_tbl"), actualColumns), createColumnProjection("bar_tbl", "bar_col")));
    }
    
    private ColumnProjection createColumnProjection(final String owner, final String name) {
        return new ColumnProjection(owner, name, null, mock(DatabaseType.class));
    }
    
    @Test
    void assertFindProjectionIndexAfterShorthandProjection() {
        assertThat(createProjectionsContextWithShorthandProjection().findProjectionIndex("bar_tbl.bar_col"), is(Optional.of(3)));
    }
    
    @Test
    void assertFindProjectionIndexWithAliasedColumn() {
        ColumnProjection columnProjection = new ColumnProjection("foo_tbl", "foo_col", "foo_alias", mock(DatabaseType.class));
        ProjectionsContext projectionsContext = new ProjectionsContext(0, 0, false, Arrays.asList(createColumnProjection("foo_tbl", "bar_col"), columnProjection));
        assertThat(projectionsContext.findProjectionIndex("foo_tbl.foo_col"), is(Optional.of(2)));
    }
    
    @Test
    void assertFindDerivedProjectionIndexWithDerivedLabel() {
        assertThat(createProjectionsContextWithDerivedProjection().findDerivedProjectionIndex("foo_tbl.bar_col", Collections.singletonMap("ORDER_BY_DERIVED_0", 5)), is(Optional.of(5)));
    }
    
    private ProjectionsContext createProjectionsContextWithDerivedProjection() {
        AggregationProjection averageProjection = new AggregationProjection(AggregationType.AVG, mock(AggregationProjectionSegment.class), null, mock(DatabaseType.class));
        averageProjection.getDerivedAggregationProjections().addAll(Arrays.asList(mock(AggregationProjection.class), mock(AggregationProjection.class)));
        ColumnProjection columnProjection = new ColumnProjection("foo_tbl", "foo_col", "order_by_derived_0", mock(DatabaseType.class));
        DerivedProjection derivedProjection = new DerivedProjection("foo_tbl.bar_col", new IdentifierValue("ORDER_BY_DERIVED_0"), mock(ColumnOrderByItemSegment.class));
        return new ProjectionsContext(0, 0, false, Arrays.asList(columnProjection, averageProjection, derivedProjection));
    }
    
    @Test
    void assertFindDerivedProjectionIndexWithSameUserAlias() {
        assertThat(createProjectionsContextWithDerivedProjection().findDerivedProjectionIndex("foo_tbl.bar_col", Collections.singletonMap("ORDER_BY_DERIVED_0", 1)), is(Optional.of(5)));
    }
    
    @Test
    void assertFindDerivedProjectionIndexWithoutDerivedLabel() {
        assertThat(createProjectionsContextWithDerivedProjection().findDerivedProjectionIndex("foo_tbl.bar_col", Collections.emptyMap()), is(Optional.empty()));
    }
    
    @Test
    void assertFindDerivedProjectionIndexWithoutDerivedProjection() {
        assertThat(createProjectionsContextWithShorthandProjection().findDerivedProjectionIndex("foo_tbl.bar_col", Collections.singletonMap("bar_col", 2)), is(Optional.empty()));
    }
    
    @Test
    void assertFindProjectionIndexFailure() {
        Projection projection = getColumnProjection();
        ProjectionsContext projectionsContext = new ProjectionsContext(0, 0, true, Collections.singleton(projection));
        Optional<Integer> actual = projectionsContext.findProjectionIndex("");
        assertFalse(actual.isPresent());
    }
    
    @Test
    void assertGetAggregationProjections() {
        Projection projection = getAggregationProjection();
        Collection<AggregationProjection> items = new ProjectionsContext(0, 0, true, Arrays.asList(projection, getColumnProjection())).getAggregationProjections();
        assertTrue(items.contains(projection));
        assertThat(items.size(), is(1));
    }
    
    private AggregationProjection getAggregationProjection() {
        return new AggregationProjection(AggregationType.COUNT, new AggregationProjectionSegment(0, 0, AggregationType.COUNT, "(column)"), new IdentifierValue("c"), mock(DatabaseType.class));
    }
    
    @Test
    void assertGetAggregationDistinctProjections() {
        Projection projection = getAggregationDistinctProjection();
        Collection<AggregationDistinctProjection> items = new ProjectionsContext(0, 0, true, Arrays.asList(projection, getColumnProjection())).getAggregationDistinctProjections();
        assertTrue(items.contains(projection));
        assertThat(items.size(), is(1));
    }
    
    private AggregationDistinctProjection getAggregationDistinctProjection() {
        return new AggregationDistinctProjection(0, 0, AggregationType.COUNT, new AggregationProjectionSegment(0, 0, AggregationType.COUNT, "(DISTINCT column)"), new IdentifierValue("c"), "column",
                mock(DatabaseType.class));
    }
    
    private ColumnProjection getColumnProjection() {
        return new ColumnProjection("table", "name", null, mock(DatabaseType.class));
    }
    
    @Test
    void assertGetExpandProjections() {
        ColumnProjection columnProjection1 = new ColumnProjection(null, "col1", null, mock(DatabaseType.class));
        ColumnProjection columnProjection2 = new ColumnProjection(null, "col2", null, mock(DatabaseType.class));
        ColumnProjection columnProjection3 = new ColumnProjection(null, "col3", null, mock(DatabaseType.class));
        DerivedProjection derivedProjection = new DerivedProjection("col3", new IdentifierValue("a3"), null);
        ShorthandProjection shorthandProjection = new ShorthandProjection(null, Arrays.asList(columnProjection2, columnProjection3));
        ProjectionsContext actual = new ProjectionsContext(0, 0, false, Arrays.asList(columnProjection1, shorthandProjection, derivedProjection));
        assertThat(actual.getExpandProjections().size(), is(3));
        assertThat(actual.getExpandProjections().get(0), is(columnProjection1));
        assertThat(actual.getExpandProjections().get(1), is(columnProjection2));
        assertThat(actual.getExpandProjections().get(2), is(columnProjection3));
    }
    
    @Test
    void assertIsContainsLastInsertIdProjection() {
        ProjectionsContext lastInsertIdProjection = new ProjectionsContext(0, 0, false,
                Collections.singletonList(new ExpressionProjection(new ExpressionProjectionSegment(0, 0, "LAST_INSERT_ID()"), new IdentifierValue("id"), mock(DatabaseType.class))));
        assertTrue(lastInsertIdProjection.isContainsLastInsertIdProjection());
        ProjectionsContext maxProjection = new ProjectionsContext(0, 0, false,
                Collections.singletonList(new ExpressionProjection(new ExpressionProjectionSegment(0, 0, "MAX(id)"), new IdentifierValue("max"), mock(DatabaseType.class))));
        assertFalse(maxProjection.isContainsLastInsertIdProjection());
    }
    
    @Test
    void assertIsContainsLastInsertIdProjectionWithDerivedProjection() {
        DerivedProjection derivedProjection = new DerivedProjection("LAST_INSERT_ID()", new IdentifierValue("ORDER_BY_DERIVED_0"), mock(ColumnOrderByItemSegment.class));
        assertFalse(new ProjectionsContext(0, 0, false, Collections.singleton(derivedProjection)).isContainsLastInsertIdProjection());
    }
    
    @Test
    void assertNotFindColumnProjectionWithOutOfIndex() {
        ProjectionsContext projectionsContext = new ProjectionsContext(0, 0, true, Collections.emptySet());
        assertFalse(projectionsContext.findColumnProjection(1).isPresent());
    }
    
    @Test
    void assertNotFindColumnProjectionWithNotColumnProjection() {
        Projection mockProjection = mock(Projection.class);
        when(mockProjection.getColumnLabel()).thenReturn("label");
        when(mockProjection.getExpression()).thenReturn("expression");
        ProjectionsContext projectionsContext = new ProjectionsContext(0, 0, true, Collections.singleton(mockProjection));
        assertFalse(projectionsContext.findColumnProjection(1).isPresent());
    }
    
    @Test
    void assertFindColumnProjection() {
        ProjectionsContext projectionsContext = new ProjectionsContext(0, 0, true, Collections.singleton(getColumnProjection()));
        assertTrue(projectionsContext.findColumnProjection(1).isPresent());
    }
}
