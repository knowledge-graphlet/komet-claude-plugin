/*
 * Copyright © 2026 Knowledge Graphlet / IKE Network
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package network.ike.komet.claude.questionnaire.exchange;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;

/**
 * Fetches a record of the NIH CDE Repository by its identifier, as JSON, which is the fuller of
 * the repository's two forms of a record. The repository gives a record out with no sign-in.
 *
 * <p>Only the repository is asked, and only for an identifier that is letters, digits, hyphens
 * and underscores, so no text of a record can turn a request to another address. A redirect is
 * not followed, and a text longer than {@link #LIMIT} is not taken. Nothing of the person or of
 * the knowledge base is sent: a request is the address alone.
 */
final class CdeFetch {

    /** The repository's host. */
    static final String HOST = "cde.nlm.nih.gov";

    /** The longest text taken for one record, in bytes. The longest of the records NIH endorses is about 210,000. */
    static final int LIMIT = 16 * 1024 * 1024;

    private static final Duration CONNECT = Duration.ofSeconds(15);
    private static final Duration ANSWER = Duration.ofSeconds(60);

    private CdeFetch() {
    }

    /** A record that was not fetched, with the reason in words for the person. */
    static final class NotFetched extends RuntimeException {
        private static final long serialVersionUID = 1L;

        NotFetched(String reason) {
            super(reason);
        }
    }

    /** @return a client that follows no redirect */
    static HttpClient client() {
        return HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).connectTimeout(CONNECT).build();
    }

    /**
     * @param kind the kind of record
     * @param id   its identifier
     * @return the address the repository gives the record's JSON out at
     * @throws IllegalArgumentException for an identifier that is not letters, digits, hyphens and underscores
     */
    static String address(CdeRecord.Kind kind, String id) {
        if (!ReceivedRecords.isIdentifier(id)) {
            throw new IllegalArgumentException("not an identifier of the NIH CDE Repository: " + id);
        }
        return "https://" + HOST + (kind == CdeRecord.Kind.FORM ? "/api/form/" : "/api/de/") + id;
    }

    /**
     * Fetches the record of an identifier: the form of that identifier, or else the data element.
     *
     * @param http the client
     * @param id   the identifier
     * @return the record's text and the address it came from
     * @throws NotFetched when the repository has no record of the identifier, or does not answer with one
     */
    static CdeImport.Source record(HttpClient http, String id) {
        if (!ReceivedRecords.isIdentifier(id)) {
            throw new NotFetched("\"" + CdeToQuestionnaire.oneLine(id) + "\" is not an identifier of the NIH CDE Repository:"
                    + " one is letters, digits, hyphens and underscores, as FJKBiPuDC.");
        }
        return fetch(http, CdeRecord.Kind.FORM, id).or(() -> fetch(http, CdeRecord.Kind.ELEMENT, id)).orElseThrow(() -> new NotFetched(
                "The NIH CDE Repository has no form and no data element with the identifier " + id + "."));
    }

    /**
     * Fetches the record of a data element.
     *
     * @param http the client
     * @param id   the element's identifier
     * @return the record's text and the address it came from; empty when the repository has no such element
     * @throws NotFetched when the repository does not answer with a record
     */
    static Optional<CdeImport.Source> element(HttpClient http, String id) {
        return ReceivedRecords.isIdentifier(id) ? fetch(http, CdeRecord.Kind.ELEMENT, id) : Optional.empty();
    }

    /** One request; empty when the repository answers that it has no such record. */
    private static Optional<CdeImport.Source> fetch(HttpClient http, CdeRecord.Kind kind, String id) {
        String address = address(kind, id);
        HttpRequest request = HttpRequest.newBuilder(URI.create(address)).timeout(ANSWER).header("Accept", "application/json").GET().build();
        try {
            HttpResponse<InputStream> response = http.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                if (response.statusCode() == 404) {
                    return Optional.empty();
                }
                if (response.statusCode() != 200) {
                    throw new NotFetched("The NIH CDE Repository answered " + response.statusCode() + " for " + address + ".");
                }
                byte[] bytes = body.readNBytes(LIMIT + 1);
                if (bytes.length > LIMIT) {
                    throw new NotFetched("The record at " + address + " is longer than " + LIMIT / (1024 * 1024) + " MB, and is not taken.");
                }
                return Optional.of(new CdeImport.Source(address, new String(bytes, StandardCharsets.UTF_8)));
            }
        } catch (IOException notReached) {
            throw new NotFetched("The NIH CDE Repository could not be reached at " + address + ": "
                    + (notReached.getMessage() == null ? notReached.getClass().getSimpleName() : notReached.getMessage()) + ".");
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new NotFetched("The request to the NIH CDE Repository was stopped.");
        }
    }
}
