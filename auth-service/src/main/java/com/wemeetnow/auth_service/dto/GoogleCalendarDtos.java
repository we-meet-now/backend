package com.wemeetnow.auth_service.dto;

import java.util.List;

public final class GoogleCalendarDtos {
    private GoogleCalendarDtos() {}

    public record Status(boolean connected, String email) {}
    public record Authorization(String url) {}
    public record ConnectRequest(String code, String state) {}
    public record Event(String id, String calendar, String title, String start, String end, boolean allDay) {}
    public record Events(List<Event> events) {}
}
