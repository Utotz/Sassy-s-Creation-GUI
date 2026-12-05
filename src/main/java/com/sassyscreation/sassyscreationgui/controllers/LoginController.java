package com.sassyscreation.sassyscreationgui.controllers;

import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Platform;
import javafx.beans.binding.Bindings;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.net.URL;
import java.util.ResourceBundle;
import java.util.prefs.Preferences;
import com.sassyscreation.sassyscreationgui.dao.UserDAO;
import java.sql.SQLException;
import java.util.Optional;

public class LoginController implements Initializable {

    // ---- fx:ids from LOGIN.fxml ----
    @FXML private StackPane rootPane;
    @FXML private TextField tfUsername;
    @FXML private PasswordField pfPassword;
    @FXML private TextField tfPasswordVisible;
    @FXML private CheckBox cbRemember;
    @FXML private CheckBox cbShowPassword;
    @FXML private Hyperlink linkForgot;
    @FXML private Label lblError;
    @FXML private VBox lockoutBox;
    @FXML private Label lblLockoutCountdown;
    @FXML private ProgressBar pbLockout;
    @FXML private Button btnLogin;
    @FXML private Button btnExit;
    @FXML private Label lblAttempts;

    // ---- settings ----
    /** Folder (inside resources) where all the FXML files live. */
    private static final String FXML_PATH = "/com/sassyscreation/sassyscreationgui/";

    private static final int MAX_ATTEMPTS = 3;
    private static final int LOCKOUT_SECONDS = 30;
    private static final String PREF_USERNAME = "savedUsername";

    private final Preferences prefs = Preferences.userNodeForPackage(LoginController.class);

    private final BooleanProperty lockedOut = new SimpleBooleanProperty(false);
    private int failedAttempts = 0;
    private final UserDAO userDAO = new UserDAO();
    /** Who is logged in; Change password uses it. */
    public static String currentUsername;
    private Timeline lockoutTimer;

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        // set the background image
        URL bgUrl = getClass().getResource("/drawables/login-bg.jpg");
        if (bgUrl != null) {
            rootPane.setStyle("-fx-background-image: url('" + bgUrl.toExternalForm() + "');"
                    + "-fx-background-size: cover;"
                    + "-fx-background-position: center center;"
                    + "-fx-background-repeat: no-repeat;");
        } else {
            System.out.println("login-bg.jpg not found in resources/drawables");
        }

        lblError.setText("");

        // Keep the visible and hidden password fields in sync
        tfPasswordVisible.textProperty().bindBidirectional(pfPassword.textProperty());

        // Log in is disabled while a field is empty OR while locked out
        btnLogin.disableProperty().bind(
                Bindings.createBooleanBinding(
                        () -> lockedOut.get()
                                || tfUsername.getText().trim().isEmpty()
                                || pfPassword.getText().isEmpty(),
                        tfUsername.textProperty(), pfPassword.textProperty(), lockedOut));

        // Clear the error message once the user starts typing again
        tfUsername.textProperty().addListener((obs, o, n) -> lblError.setText(""));
        pfPassword.textProperty().addListener((obs, o, n) -> lblError.setText(""));

        // Restore remembered username
        String saved = prefs.get(PREF_USERNAME, "");
        if (!saved.isEmpty()) {
            tfUsername.setText(saved);
            cbRemember.setSelected(true);
            Platform.runLater(() -> pfPassword.requestFocus());
        }
    }

    // ---- handlers referenced in the FXML ----

    @FXML
    private void handleLogin() {
        if (lockedOut.get()) {
            return; // ignore Enter key / clicks during lockout
        }

        String username = tfUsername.getText().trim();
        String password = pfPassword.getText();

        boolean correct;
        try {
            correct = userDAO.checkLogin(username, password);
        } catch (SQLException e) {
            e.printStackTrace();
            lblError.setText("Database error. Check XAMPP and the users table.");
            return;
        }

        if (correct) {
            currentUsername = username;
            failedAttempts = 0;
            lblError.setText("");
            lblAttempts.setText(MAX_ATTEMPTS + " attempts allowed before a " + LOCKOUT_SECONDS + "-second lockout");

            if (cbRemember.isSelected()) {
                prefs.put(PREF_USERNAME, username);
            } else {
                prefs.remove(PREF_USERNAME);
            }

            askSecurityQuestion(username);
            openMainScreen();
        } else {
            failedAttempts++;
            pfPassword.clear();   // do this BEFORE setting the error (clearing resets lblError)

            if (failedAttempts >= MAX_ATTEMPTS) {
                startLockout();
            } else {
                int left = MAX_ATTEMPTS - failedAttempts;
                lblError.setText("Invalid username or password.");
                lblAttempts.setText(left + (left == 1 ? " attempt" : " attempts") + " remaining");
            }
        }
    }

    @FXML
    private void handleTogglePassword() {
        boolean show = cbShowPassword.isSelected();

        tfPasswordVisible.setVisible(show);
        tfPasswordVisible.setManaged(show);
        pfPassword.setVisible(!show);
        pfPassword.setManaged(!show);

        TextField active = show ? tfPasswordVisible : pfPassword;
        active.requestFocus();
        active.positionCaret(active.getText().length()); // keep caret at the end
    }

    @FXML
    private void handleForgotPassword() {
        try {
            URL resource = getClass().getResource(FXML_PATH + "FORGOTPASSWORD.fxml");
            if (resource == null) {
                lblError.setText("FORGOTPASSWORD.fxml was not found in the resources folder.");
                return;
            }
            Parent root = new FXMLLoader(resource).load();
            Stage stage = (Stage) btnLogin.getScene().getWindow();
            stage.getScene().setRoot(root);
            stage.setTitle("Sassy's Creation - Forgot password");
        } catch (Exception e) {
            e.printStackTrace();
            lblError.setText("Could not open the forgot password screen.");
        }
    }

    @FXML
    private void handleExit() {
        Platform.exit();
    }

    // ---- helpers ----

    // =====================================================================
    //  LOGIC: FIRST LOGIN, SET THE SECURITY QUESTION
    //  Asked only while the user has none. Forgot password checks this answer.
    //  The question texts must match the ones in FORGOTPASSWORD.fxml.
    // =====================================================================
    private void askSecurityQuestion(String username) {
        try {
            if (userDAO.hasSecurityAnswer(username)) {
                return;
            }

            ChoiceDialog<String> questions = new ChoiceDialog<>(
                    "What was the name of your first pet?",
                    "What was the name of your first pet?",
                    "What is your mother's maiden name?",
                    "What was the name of your elementary school?");
            questions.setTitle("Security question");
            questions.setHeaderText("Set a security question for Forgot password");
            questions.setContentText("Question:");
            Optional<String> question = questions.showAndWait();
            if (question.isEmpty()) {
                return;   // cancelled: asked again at the next login
            }

            TextInputDialog input = new TextInputDialog();
            input.setTitle("Security question");
            input.setHeaderText(question.get());
            input.setContentText("Answer:");
            Optional<String> answer = input.showAndWait();
            if (answer.isEmpty() || answer.get().isBlank()) {
                return;
            }

            userDAO.saveSecurityAnswer(username, question.get(), answer.get());
        } catch (SQLException e) {
            e.printStackTrace();   // do not block the login
        }
    }


    /** Loads DASHBOARD.fxml and swaps it into the current window. */
    private void openMainScreen() {
        try {
            URL resource = getClass().getResource(FXML_PATH + "DASHBOARD.fxml");
            if (resource == null) {
                lblError.setText("DASHBOARD.fxml was not found in the resources folder.");
                return;
            }

            Parent root = new FXMLLoader(resource).load();

            Stage stage = (Stage) btnLogin.getScene().getWindow();
            stage.setScene(new Scene(root));
            stage.setTitle("Sassy's Creation - Dashboard");
            stage.setMaximized(true);   // remove this line if you don't want it maximized
            stage.show();
        } catch (Exception e) {
            e.printStackTrace();
            lblError.setText("Could not open the dashboard.");
        }
    }

    private void startLockout() {
        if (lockoutTimer != null) {
            lockoutTimer.stop();
        }

        lockedOut.set(true);
        setInputsDisabled(true);
        lblError.setText("");
        lblAttempts.setText("");
        lockoutBox.setVisible(true);
        lockoutBox.setManaged(true);

        final int[] remaining = {LOCKOUT_SECONDS};
        updateLockoutUi(remaining[0]);

        lockoutTimer = new Timeline(new KeyFrame(Duration.seconds(1), e -> {
            remaining[0]--;
            if (remaining[0] <= 0) {
                endLockout();
            } else {
                updateLockoutUi(remaining[0]);
            }
        }));
        lockoutTimer.setCycleCount(LOCKOUT_SECONDS);
        lockoutTimer.play();
    }

    private void updateLockoutUi(int secondsLeft) {
        lblLockoutCountdown.setText("Try again in " + secondsLeft + (secondsLeft == 1 ? " second" : " seconds"));
        pbLockout.setProgress((double) secondsLeft / LOCKOUT_SECONDS);
    }

    private void endLockout() {
        if (lockoutTimer != null) {
            lockoutTimer.stop();
        }
        failedAttempts = 0;
        lockedOut.set(false);
        lockoutBox.setVisible(false);
        lockoutBox.setManaged(false);
        lblAttempts.setText(MAX_ATTEMPTS + " attempts allowed before a " + LOCKOUT_SECONDS + "-second lockout");
        setInputsDisabled(false);
        tfUsername.requestFocus();
    }

    private void setInputsDisabled(boolean disabled) {
        tfUsername.setDisable(disabled);
        pfPassword.setDisable(disabled);
        tfPasswordVisible.setDisable(disabled);
        cbRemember.setDisable(disabled);
        cbShowPassword.setDisable(disabled);
        linkForgot.setDisable(disabled);
    }
}