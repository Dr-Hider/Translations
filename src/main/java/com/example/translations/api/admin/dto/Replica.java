package com.example.translations.api.admin.dto;

public record Replica(String name, String host, int port, String database, String username, String subscription) {
    public String address() {
        return (host.contains(":") ? "[" + host + "]" : host) + ":" + port;
    }
}
