package org.inaturalist.android;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Bundle;
import android.widget.ProgressBar;
import android.widget.Toast;

import net.openid.appauth.AuthorizationRequest;
import net.openid.appauth.AuthorizationResponse;
import net.openid.appauth.AuthorizationService;
import net.openid.appauth.AuthorizationServiceConfiguration;
import net.openid.appauth.ResponseTypeValues;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.IOException;

import okhttp3.Call;
import okhttp3.Callback;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/** Public client. AppAuth creates a fresh state and S256 verifier for each request. */
public class BrowserLoginActivity extends Activity {
    private static final int AUTHORIZE = 1;
    private static final String STATE = "authorization_state";
    private static final String HOST = "https://www.inaturalist.org";
    private static final Uri REDIRECT = Uri.parse("io.github.alanrockefeller.inatidtest:/oauth2redirect");
    private AuthorizationService service;
    private String expectedState;
    private Call profile;

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        setContentView(new ProgressBar(this));
        service = new AuthorizationService(this);
        if (saved != null) {
            expectedState = saved.getString(STATE);
            if (expectedState == null) fail();
            return;
        }

        AuthorizationServiceConfiguration config = new AuthorizationServiceConfiguration(
                Uri.parse(HOST + "/oauth/authorize"), Uri.parse(HOST + "/oauth/token"));
        AuthorizationRequest request = new AuthorizationRequest.Builder(config,
                getString(R.string.oauth_client_id), ResponseTypeValues.CODE, REDIRECT)
                .setScopes("login", "write").build();
        expectedState = request.state;
        try {
            startActivityForResult(service.getAuthorizationRequestIntent(request), AUTHORIZE);
        } catch (ActivityNotFoundException e) {
            fail();
        }
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putString(STATE, expectedState);
    }

    @Override
    protected void onActivityResult(int request, int result, Intent data) {
        super.onActivityResult(request, result, data);
        if (request != AUTHORIZE) return;
        if (result == RESULT_CANCELED) {
            finish();
            return;
        }
        AuthorizationResponse response = data == null ? null : AuthorizationResponse.fromIntent(data);
        if (response == null || response.authorizationCode == null || expectedState == null
                || !expectedState.equals(response.state)) {
            fail();
            return;
        }
        expectedState = null;
        service.performTokenRequest(response.createTokenExchangeRequest(), (token, error) -> {
            if (isFinishing() || isDestroyed()) return;
            if (error != null || token == null || token.accessToken == null) {
                fail();
                return;
            }
            fetchLogin(token.accessToken);
        });
    }

    private void fetchLogin(String token) {
        Request request = new Request.Builder().url(HOST + "/users/edit.json")
                .header("Authorization", "Bearer " + token)
                .header("User-Agent", INaturalistServiceImplementation.getUserAgent(this)).build();
        profile = new OkHttpClient.Builder().followRedirects(false).build().newCall(request);
        profile.enqueue(new Callback() {
            @Override
            public void onFailure(Call call, IOException error) {
                runOnUiThread(BrowserLoginActivity.this::fail);
            }

            @Override
            public void onResponse(Call call, Response response) {
                try (Response ignored = response) {
                    if (response.isSuccessful() && response.body() != null) {
                        String login = new JSONObject(response.body().string()).optString("login");
                        if (!login.isEmpty()) {
                            runOnUiThread(() -> complete(login, token));
                            return;
                        }
                    }
                } catch (IOException | JSONException e) {
                    // Never log authorization responses or user profile data.
                }
                runOnUiThread(BrowserLoginActivity.this::fail);
            }
        });
    }

    private void complete(String login, String token) {
        if (isFinishing() || isDestroyed()) return;
        SharedPreferences prefs = getSharedPreferences("iNaturalistPreferences", MODE_PRIVATE);
        String previous = prefs.getString("username", null);
        if (previous != null && !previous.equalsIgnoreCase(login)) {
            fail();
            return;
        }
        prefs.edit().putString("username", login).putString("credentials", token)
                .putString("login_type", INaturalistServiceImplementation.LoginType.PKCE.name())
                .remove("password").remove("jwt_token").remove("jwt_token_expiration").apply();
        INaturalistService.callService(this,
                new Intent(INaturalistService.ACTION_FIRST_SYNC, null, this, INaturalistService.class));
        setResult(RESULT_OK);
        finish();
    }

    private void fail() {
        if (isFinishing() || isDestroyed()) return;
        Toast.makeText(this, R.string.authentication_failed, Toast.LENGTH_LONG).show();
        finish();
    }

    @Override
    protected void onDestroy() {
        if (profile != null) profile.cancel();
        if (service != null) service.dispose();
        super.onDestroy();
    }
}
