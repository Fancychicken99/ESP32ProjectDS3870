package edu.tntech.ds3870.rsvpreaders;

import android.app.Activity;
import com.auth0.android.Auth0;
import com.auth0.android.authentication.AuthenticationException;
import com.auth0.android.callback.Callback;
import com.auth0.android.provider.WebAuthProvider;
import com.auth0.android.result.Credentials;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONException;
import org.json.JSONObject;

final class WebsiteSync {
    private static final String AUDIENCE = "https://rsvp-reader-api.ds3870";
    private static final String ENDPOINT = "https://eyequeue.duckdns.org/api/v1/finished-books";

    static void start(Activity activity, Executor worker, List<FinishedBooks.FinishedBook> books,
                      Consumer<String> status) {
        Auth0 auth = new Auth0(activity);
        WebAuthProvider.login(auth)
                .withScheme(activity.getPackageName())
                .withAudience(AUDIENCE)
                .withScope("openid profile email")
                .withParameters(java.util.Collections.singletonMap("prompt", "login"))
                .start(activity, new Callback<Credentials, AuthenticationException>() {
                    @Override public void onSuccess(Credentials credentials) {
                        activity.runOnUiThread(() -> {
                            if (activity.isDestroyed() || activity.isFinishing()) return;
                            worker.execute(() -> {
                                String result = uploadBooks(books, credentials.getAccessToken());
                                activity.runOnUiThread(() -> status.accept(result));
                            });
                        });
                    }

                    @Override public void onFailure(AuthenticationException error) {
                        activity.runOnUiThread(() -> status.accept(
                                "Could not complete website sign-in. Your books are still on this phone."));
                    }
                });
    }

    private static String uploadBooks(List<FinishedBooks.FinishedBook> books, String token) {
        int acknowledged = 0;
        try {
            for (FinishedBooks.FinishedBook book : books) {
                if (Thread.currentThread().isInterrupted()) throw new IOException("Upload stopped.");
                upload(book, token);
                acknowledged++;
            }
            return "Website confirmed " + acknowledged + " of " + books.size() + " finished books.";
        } catch (IOException error) {
            return "Website confirmed " + acknowledged + " of " + books.size()
                    + " finished books. " + (error.getMessage() == null
                    ? "Check your internet connection." : error.getMessage()) + " Tap upload to retry.";
        } catch (JSONException error) {
            return "Could not prepare a finished book for upload. Your books are still on this phone.";
        }
    }

    private static void upload(FinishedBooks.FinishedBook book, String token)
            throws IOException, JSONException {
        String title = book.title.trim();
        if (title.codePointCount(0, title.length()) > 255) {
            title = title.substring(0, title.offsetByCodePoints(0, 255));
        }
        byte[] payload = new JSONObject()
                .put("bookId", book.id)
                .put("title", title.isEmpty() ? "Untitled book" : title)
                .put("activeReadingSeconds", book.seconds)
                .put("receivedAt", Instant.ofEpochMilli(book.receivedAt).toString())
                .toString().getBytes(StandardCharsets.UTF_8);

        HttpsURLConnection connection = (HttpsURLConnection) new URL(ENDPOINT).openConnection();
        try {
            connection.setConnectTimeout(15000);
            connection.setReadTimeout(15000);
            connection.setInstanceFollowRedirects(false);
            connection.setRequestMethod("POST");
            connection.setRequestProperty("Authorization", "Bearer " + token);
            connection.setRequestProperty("Content-Type", "application/json");
            connection.setDoOutput(true);
            connection.setFixedLengthStreamingMode(payload.length);
            try (OutputStream output = connection.getOutputStream()) {
                output.write(payload);
            }
            int result = connection.getResponseCode();
            if (result == 401) throw new IOException("Website sign-in expired or was rejected.");
            if (result == 403) throw new IOException("This account could not upload reading records.");
            if (result == 404) throw new IOException("The website upload endpoint is unavailable.");
            if (result != 200) throw new IOException("The website returned HTTP " + result + ".");
            try (InputStream input = connection.getInputStream()) {
                byte[] reply = new byte[4096];
                int length = 0;
                int read;
                while (length < reply.length && (read = input.read(reply, length, reply.length - length)) != -1) {
                    length += read;
                }
                JSONObject acknowledgement = new JSONObject(new String(reply, 0, length, StandardCharsets.UTF_8));
                if (!book.id.equals(acknowledgement.optString("bookId"))
                        || !"saved".equals(acknowledgement.optString("status"))) {
                    throw new IOException("The website did not confirm the book.");
                }
            } catch (JSONException malformed) {
                throw new IOException("The website returned an unreadable confirmation.", malformed);
            }
        } finally {
            connection.disconnect();
        }
    }

    private WebsiteSync() {}
}
