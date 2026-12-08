package com.akansh.sharex.server;

import org.junit.Test;

import static org.junit.Assert.*;

public class UploadStorageTest {
    @Test public void concurrentUploadsShareCapacityAndReleaseItOnCompletion() throws Exception {
        long firstUpload = UploadStorage.MAX_REQUEST_BYTES - 1024;
        UploadStorage.reserve(firstUpload);
        try {
            UploadStorage.Rejected busy = assertThrows(UploadStorage.Rejected.class,
                    () -> UploadStorage.reserve(1025));
            assertEquals(503, busy.status);
            UploadStorage.reserve(1024);
            UploadStorage.release(1024);
        } finally {
            UploadStorage.release(firstUpload);
        }
        UploadStorage.reserve(UploadStorage.MAX_REQUEST_BYTES);
        UploadStorage.release(UploadStorage.MAX_REQUEST_BYTES);
    }
}
