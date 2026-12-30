package com.cituccs.studyflow.DTO;

import com.cituccs.studyflow.Entity.TimeBlock;
import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.time.LocalTime;

@JsonIgnoreProperties(ignoreUnknown = true)
public class TimeBlockRequest {

    private int scheduleID;
    private String blockType;
    private String courseCode;
    private String title;
    private String dayOfWeek;
    private LocalTime startTime;
    private LocalTime endTime;
    private String roomLocation;
    private String priorityLevel;
    private String colorHex;

    @JsonAlias("isVerified")
    private Boolean verified;

    public TimeBlockRequest() {}

    public int getScheduleID() {
        return scheduleID;
    }

    public void setScheduleID(int scheduleID) {
        this.scheduleID = scheduleID;
    }

    public String getBlockType() {
        return blockType;
    }

    public void setBlockType(String blockType) {
        this.blockType = blockType;
    }

    public String getCourseCode() {
        return courseCode;
    }

    public void setCourseCode(String courseCode) {
        this.courseCode = courseCode;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getDayOfWeek() {
        return dayOfWeek;
    }

    public void setDayOfWeek(String dayOfWeek) {
        this.dayOfWeek = dayOfWeek;
    }

    public LocalTime getStartTime() {
        return startTime;
    }

    public void setStartTime(LocalTime startTime) {
        this.startTime = startTime;
    }

    public LocalTime getEndTime() {
        return endTime;
    }

    public void setEndTime(LocalTime endTime) {
        this.endTime = endTime;
    }

    public String getRoomLocation() {
        return roomLocation;
    }

    public void setRoomLocation(String roomLocation) {
        this.roomLocation = roomLocation;
    }

    public String getPriorityLevel() {
        return priorityLevel;
    }

    public void setPriorityLevel(String priorityLevel) {
        this.priorityLevel = priorityLevel;
    }

    public String getColorHex() {
        return colorHex;
    }

    public void setColorHex(String colorHex) {
        this.colorHex = colorHex;
    }

    public Boolean getVerified() {
        return verified;
    }

    public void setVerified(Boolean verified) {
        this.verified = verified;
    }

    public TimeBlock toEntity() {
        TimeBlock block = new TimeBlock();
        block.setScheduleID(this.scheduleID);
        block.setBlockType(this.blockType);
        block.setCourseCode(this.courseCode);
        block.setTitle(this.title);
        block.setDayOfWeek(this.dayOfWeek);
        block.setStartTime(this.startTime);
        block.setEndTime(this.endTime);
        block.setRoomLocation(this.roomLocation);
        block.setPriorityLevel(this.priorityLevel);
        block.setColorHex(this.colorHex);
        if (this.verified != null) {
            block.setVerified(this.verified);
        }
        return block;
    }
}
