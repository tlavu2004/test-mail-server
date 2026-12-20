/*
 * Copyright 2024 (c) Truong Le Anh Vu
 * <p>
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * <p>
 * http://www.apache.org/licenses/LICENSE-2.0
 * <p>
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package io.github.tlavu2004.testmailserver.network;

import java.util.concurrent.ThreadFactory;

import io.netty.channel.MultiThreadIoEventLoopGroup;
import io.netty.channel.nio.NioIoHandler;

/**
 * {@link MultiThreadIoEventLoopGroup} with daemon threads.
 *
 * @author <a href="mailto:truongleanhvu20052004@gmail.com">Truong Le Anh Vu</a>
 */
public class DaemonEventLoopGroup extends MultiThreadIoEventLoopGroup {

    /**
     * Constructor.
     *
     * @param namePrefix threads name prefix
     */
    public DaemonEventLoopGroup(String namePrefix) {
        super(0, new DaemonThreadFactory(namePrefix), NioIoHandler.newFactory());
    }

    private static class DaemonThreadFactory implements ThreadFactory {

        private final String namePrefix;
        private int counter;

        public DaemonThreadFactory(String namePrefix) {
            this.namePrefix = namePrefix;
        }

        @Override
        public Thread newThread(Runnable runnable) {
            final Thread thread = new Thread(runnable);
            thread.setDaemon(true);
            thread.setName(namePrefix + (counter++));
            return thread;
        }
    }
}
