package com.wemeetnow.chat_service.dto;

public record HomeNotificationPreferenceDto(
        Boolean remindPreAlert, Boolean remindD1, Boolean remindDday,
        Boolean scheduleChange, Boolean scheduleDelete, Boolean calendarCreate, Boolean calendarChange) {
    public boolean complete() {
        return remindPreAlert != null && remindD1 != null && remindDday != null && scheduleChange != null
                && scheduleDelete != null && calendarCreate != null && calendarChange != null;
    }
}
