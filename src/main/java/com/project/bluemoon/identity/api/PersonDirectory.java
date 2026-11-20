package com.project.bluemoon.identity.api;

public interface PersonDirectory {

    void requireExists(Long personId);

    boolean existsById(Long personId);
}
