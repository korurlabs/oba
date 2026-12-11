package com.korur.oba.shrine.identity.dto;

// 1. Framework-level

// 2. Third-party
import io.swagger.v3.oas.annotations.media.Schema;

// 3. Java SDK
import java.util.List;

// 4. Internal
import com.korur.oba.shrine.identity.entity.User;
import com.korur.oba.dojo.dto.QueryRequest;
import com.korur.oba.shrine.identity.enums.UserGender;
import com.korur.oba.shrine.identity.enums.UserPosition;
import com.korur.oba.shrine.identity.enums.UserPreferredLanguage;
import com.korur.oba.shrine.identity.enums.UserStatus;

public class UserQueryRequest extends QueryRequest {

    @Schema(description = "User statuses")
    private List<UserStatus> userStatuses;

    @Schema(description = "User position filter")
    private UserPosition userPosition;

    @Schema(description = "User gender filter")
    private UserGender userGender;

    @Schema(description = "Preferred language filter")
    private UserPreferredLanguage userPreferredLanguage;

    @Schema(description = "Search keyword")
    private String search;

    public List<UserStatus> getUserStatuses() {
        return userStatuses;
    }

    public void setUserStatuses(List<UserStatus> userStatuses) {
        this.userStatuses = userStatuses;
    }

    public UserPosition getUserPosition() {
        return userPosition;
    }

    public void setUserPosition(UserPosition userPosition) {
        this.userPosition = userPosition;
    }

    public UserGender getUserGender() {
        return userGender;
    }

    public void setUserGender(UserGender userGender) {
        this.userGender = userGender;
    }

    public UserPreferredLanguage getUserPreferredLanguage() {
        return userPreferredLanguage;
    }

    public void setUserPreferredLanguage(UserPreferredLanguage userPreferredLanguage) {
        this.userPreferredLanguage = userPreferredLanguage;
    }

    public String getSearch() {
        return search;
    }

    public void setSearch(String search) {
        this.search = search;
    }

    @Override
    protected Class<?> getSortEntityClass() {
        return User.class;
    }
}
