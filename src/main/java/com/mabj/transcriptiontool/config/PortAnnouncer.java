package com.mabj.transcriptiontool.config;

import org.springframework.boot.web.server.context.WebServerInitializedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.stereotype.Component;

@Component
public class PortAnnouncer implements ApplicationListener<WebServerInitializedEvent> {

    /** Tauri (Rust) läser sidecarens stdout och letar efter raden som börjar med "PORT=". */
    @Override
    public void onApplicationEvent(WebServerInitializedEvent event) {
        System.out.println("PORT=" + event.getWebServer().getPort());
        System.out.flush();
    }
}
