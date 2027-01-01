package com.cituccs.studyflow.DTO;

public class PushNotificationPayload {

    private Integer userId;
    private Integer reminderId;
    private Integer blockId;
    private String title;
    private String body;
    private String tag;
    private String url;
    private String startsAt;
    private Integer offsetMinutes;
    private String anchor;
    private String blockType;

    public PushNotificationPayload() {}

    public PushNotificationPayload(Integer reminderId,
                                   Integer blockId,
                                   String title,
                                   String body,
                                   String tag,
                                   String url,
                                   String startsAt,
                                   Integer offsetMinutes) {
        this.reminderId = reminderId;
        this.blockId = blockId;
        this.title = title;
        this.body = body;
        this.tag = tag;
        this.url = url;
        this.startsAt = startsAt;
        this.offsetMinutes = offsetMinutes;
    }

    public Integer getUserId() {
        return userId;
    }

    public void setUserId(Integer userId) {
        this.userId = userId;
    }

    public Integer getReminderId() {
        return reminderId;
    }

    public void setReminderId(Integer reminderId) {
        this.reminderId = reminderId;
    }

    public Integer getBlockId() {
        return blockId;
    }

    public void setBlockId(Integer blockId) {
        this.blockId = blockId;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getBody() {
        return body;
    }

    public void setBody(String body) {
        this.body = body;
    }

    public String getTag() {
        return tag;
    }

    public void setTag(String tag) {
        this.tag = tag;
    }

    public String getUrl() {
        return url;
    }

    public void setUrl(String url) {
        this.url = url;
    }

    public String getStartsAt() {
        return startsAt;
    }

    public void setStartsAt(String startsAt) {
        this.startsAt = startsAt;
    }

    public Integer getOffsetMinutes() {
        return offsetMinutes;
    }

    public void setOffsetMinutes(Integer offsetMinutes) {
        this.offsetMinutes = offsetMinutes;
    }

    public String getAnchor() {
        return anchor;
    }

    public void setAnchor(String anchor) {
        this.anchor = anchor;
    }

    public String getBlockType() {
        return blockType;
    }

    public void setBlockType(String blockType) {
        this.blockType = blockType;
    }
}
