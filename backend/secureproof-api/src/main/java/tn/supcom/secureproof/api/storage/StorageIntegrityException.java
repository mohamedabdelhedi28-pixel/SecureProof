package tn.supcom.secureproof.api.storage;

/** A stored file is not what this application wrote: modified, swapped or not encrypted. */
public class StorageIntegrityException extends IllegalStateException {

    StorageIntegrityException(String message, Throwable cause) {
        super(message, cause);
    }
}
