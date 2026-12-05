package com.sassyscreation.sassyscreationgui.dao;

import com.sassyscreation.sassyscreationgui.db.DBConnection;

import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Base64;

public class UserDAO {

    // =====================================================================
    //  LOGIC: CHECK A USERNAME AND PASSWORD
    //  The database keeps a salt and a hash, never the password. We hash the
    //  typed password with the saved salt and compare the two hashes.
    // =====================================================================

    public boolean checkLogin(String username, String password) throws SQLException {
        createFirstUser();
        String sql = "SELECT password_hash, password_salt FROM users WHERE username = ?";

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return false;
                }
                byte[] salt = Base64.getDecoder().decode(rs.getString("password_salt"));
                return hash(password, salt).equals(rs.getString("password_hash"));
            }
        }
    }   // checkLogin ends here

    // =====================================================================
    //  LOGIC: SAVE A NEW PASSWORD (new salt, new hash)
    // =====================================================================

    public void changePassword(String username, String newPassword) throws SQLException {
        String sql = "UPDATE users SET password_hash = ?, password_salt = ? WHERE username = ?";
        byte[] salt = newSalt();

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, hash(newPassword, salt));
            ps.setString(2, Base64.getEncoder().encodeToString(salt));
            ps.setString(3, username);
            if (ps.executeUpdate() == 0) {
                throw new SQLException("User not found.");
            }
        }
    }   // changePassword ends here

    // =====================================================================
    //  LOGIC: FIRST RUN
    //  If the table is empty, create the starting account (admin / admin123).
    //  Change this password inside the app afterwards.
    // =====================================================================

    private void createFirstUser() throws SQLException {
        String countSql = "SELECT COUNT(*) FROM users";
        String insertSql = "INSERT INTO users (username, password_hash, password_salt) VALUES (?, ?, ?)";

        try (Connection conn = DBConnection.getConnection()) {
            try (PreparedStatement ps = conn.prepareStatement(countSql);
                 ResultSet rs = ps.executeQuery()) {
                rs.next();
                if (rs.getInt(1) > 0) {
                    return;
                }
            }
            byte[] salt = newSalt();
            try (PreparedStatement ps = conn.prepareStatement(insertSql)) {
                ps.setString(1, "admin");
                ps.setString(2, hash("admin123", salt));
                ps.setString(3, Base64.getEncoder().encodeToString(salt));
                ps.executeUpdate();
            }
        }
    }   // createFirstUser ends here

    // =====================================================================
    //  LOGIC: SECURITY QUESTION (used by Forgot password)
    //  The answer is stored like a password: salt + hash. Capital letters and
    //  outer spaces are ignored, so "Buddy " and "buddy" are the same answer.
    // =====================================================================

    public boolean hasSecurityAnswer(String username) throws SQLException {
        String sql = "SELECT answer_hash FROM users WHERE username = ?";
        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getString("answer_hash") != null;
            }
        }
    }   // hasSecurityAnswer ends here

    public void saveSecurityAnswer(String username, String question, String answer) throws SQLException {
        String sql = "UPDATE users SET security_question = ?, answer_hash = ?, answer_salt = ? "
                + "WHERE username = ?";
        byte[] salt = newSalt();

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, question);
            ps.setString(2, hash(answer.trim().toLowerCase(), salt));
            ps.setString(3, Base64.getEncoder().encodeToString(salt));
            ps.setString(4, username);
            if (ps.executeUpdate() == 0) {
                throw new SQLException("User not found.");
            }
        }
    }   // saveSecurityAnswer ends here

    public boolean checkSecurityAnswer(String username, String question, String answer) throws SQLException {
        String sql = "SELECT answer_hash, answer_salt FROM users "
                + "WHERE username = ? AND security_question = ?";

        try (Connection conn = DBConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {

            ps.setString(1, username);
            ps.setString(2, question);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return false;
                }
                byte[] salt = Base64.getDecoder().decode(rs.getString("answer_salt"));
                return hash(answer.trim().toLowerCase(), salt).equals(rs.getString("answer_hash"));
            }
        }
    }   // checkSecurityAnswer ends here

    private byte[] newSalt() {
        byte[] salt = new byte[16];
        new SecureRandom().nextBytes(salt);
        return salt;
    }

    // PBKDF2 is built into Java: it mixes the password and salt many times (slow to guess).
    private String hash(String password, byte[] salt) throws SQLException {
        try {
            PBEKeySpec spec = new PBEKeySpec(password.toCharArray(), salt, 65536, 256);
            SecretKeyFactory factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256");
            return Base64.getEncoder().encodeToString(factory.generateSecret(spec).getEncoded());
        } catch (GeneralSecurityException e) {
            throw new SQLException("Could not hash the password.", e);
        }
    }
}