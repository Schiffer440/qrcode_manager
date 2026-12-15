package main.java.com.example.qrcode_manager;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

@SpringBootApplication
public class QrcodeManagerApplication {

	public static void main(String[] args) {
		SpringApplication.run(QrcodeManagerApplication.class, args);
	}

	@Bean
	CommandLineRunner testConnection(DataSource dataSource) {
		return args -> {
			try (
					Connection connection = dataSource.getConnection();
					Statement statement = connection.createStatement();
					ResultSet result = statement.executeQuery(
							"SELECT current_database()"
					)
			) {
				if (result.next()) {
					System.out.println(
							"Supabase connecté ! Base : " + result.getString(1)
					);
				}
			}
		};
	}
}