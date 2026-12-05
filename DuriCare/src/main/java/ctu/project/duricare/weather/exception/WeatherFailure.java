package ctu.project.duricare.weather.exception;

/** Only allowlisted codes cross the API boundary; provider/SQL messages are never exposed. */
public final class WeatherFailure extends RuntimeException {
    private final int status;
    private final String code;
    public WeatherFailure(int status, String code) {
        super(code);
        this.status = status;
        this.code = code;
    }
    public int status() {
        return status;
    }
    public String code() {
        return code;
    }
    public static WeatherFailure invalid(String code) {
        return new WeatherFailure(400, code);
    }
    public static WeatherFailure unavailable() {
        return new WeatherFailure(503, "weather_store_unavailable");
    }
}
