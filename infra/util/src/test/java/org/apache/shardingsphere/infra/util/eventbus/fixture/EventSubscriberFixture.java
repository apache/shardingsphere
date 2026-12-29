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

package org.apache.shardingsphere.infra.util.eventbus.fixture;

import com.google.common.eventbus.Subscribe;
import lombok.Getter;
import org.apache.shardingsphere.infra.util.eventbus.EventSubscriber;

import java.util.LinkedList;
import java.util.List;

/**
 * Event subscriber fixture.
 */
@Getter
public final class EventSubscriberFixture implements EventSubscriber {
    
    private final List<String> events = new LinkedList<>();
    
    /**
     * Listen.
     *
     * @param event event
     */
    @SuppressWarnings("unused")
    @Subscribe
    public void listen(final String event) {
        events.add(event);
    }
}
