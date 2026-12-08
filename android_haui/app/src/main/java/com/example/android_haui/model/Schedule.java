package com.example.android_haui.model;

public class Schedule {
    private final int id;
    private final String roomCode;
    private final String title;
    private final String organizer;
    private final long startAt;
    private final long endAt;
    private final String note;
    private final int requesterId;
    private final String requesterName;
    private final String status;

    public Schedule(int id, String roomCode, String title, String organizer,
                    long startAt, long endAt, String note, int requesterId,
                    String requesterName, String status) {
        this.id = id;
        this.roomCode = roomCode;
        this.title = title;
        this.organizer = organizer;
        this.startAt = startAt;
        this.endAt = endAt;
        this.note = note;
        this.requesterId = requesterId;
        this.requesterName = requesterName;
        this.status = status;
    }

    public int getId() { return id; }
    public String getRoomCode() { return roomCode; }
    public String getTitle() { return title; }
    public String getOrganizer() { return organizer; }
    public long getStartAt() { return startAt; }
    public long getEndAt() { return endAt; }
    public String getNote() { return note; }
    public int getRequesterId() { return requesterId; }
    public String getRequesterName() { return requesterName; }
    public String getStatus() { return status; }
}
