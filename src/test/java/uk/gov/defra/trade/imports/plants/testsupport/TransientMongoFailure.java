package uk.gov.defra.trade.imports.plants.testsupport;

import com.mongodb.MongoCommandException;
import com.mongodb.ServerAddress;
import java.util.List;
import org.bson.BsonArray;
import org.bson.BsonDocument;
import org.bson.BsonDouble;
import org.bson.BsonInt32;
import org.bson.BsonString;

/** Commit failures in the shape MongoDB really produces them. */
public final class TransientMongoFailure {

    private TransientMongoFailure() {
    }

    public static MongoCommandException writeConflictOnNotificationSave() {
        return commandFailure(112, "WriteConflict",
            "Write conflict during plan execution and yielding is disabled.",
            "TransientTransactionError");
    }

    public static MongoCommandException unknownCommitResultOnServerShutdown() {
        return commandFailure(91, "ShutdownInProgress", "The server is shutting down",
            "UnknownTransactionCommitResult");
    }

    private static MongoCommandException commandFailure(int code, String codeName, String errmsg,
        String errorLabel) {
        BsonDocument response = new BsonDocument()
            .append("ok", new BsonDouble(0.0))
            .append("code", new BsonInt32(code))
            .append("codeName", new BsonString(codeName))
            .append("errmsg", new BsonString(errmsg))
            .append("errorLabels", new BsonArray(List.of(new BsonString(errorLabel))));
        return new MongoCommandException(response, new ServerAddress());
    }
}
