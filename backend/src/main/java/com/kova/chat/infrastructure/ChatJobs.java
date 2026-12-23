package com.kova.chat.infrastructure;

import com.kova.chat.application.ChatService;
import com.kova.shared.config.WorkerSchedulingConfig;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** Every minute: tell people about messages they haven't read (SYSTEM.md §7). */
@Component
@Profile("worker")
@ConditionalOnProperty(name = WorkerSchedulingConfig.JOBS_ENABLED, matchIfMissing = true)
class ChatJobs {

    private final ChatService chat;

    ChatJobs(ChatService chat) {
        this.chat = chat;
    }

    @Scheduled(fixedDelayString = "${kova.jobs.sweep-interval:1m}", initialDelayString = "25s")
    @SchedulerLock(name = "chat.tell-unread", lockAtMostFor = "PT5M")
    void tellUnread() {
        chat.tellUnread();
    }
}
