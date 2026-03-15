package com.camal.terminalpromptmoderator.service;

enum GeminiBatchStatus {
    QUEUED,
    RUNNING,
    SUCCEEDED,
    FAILED,
    TIMED_OUT,
    SKIPPED
}
