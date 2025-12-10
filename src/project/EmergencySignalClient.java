package project;

import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PrintWriter;
import java.net.Socket;
import java.util.Scanner;


/**
 * Simple console client to send emergency messages
 * to the TrafficControlApp via a TCP socket.
 *
 * Now supports connecting to a remote server (not just localhost).
 */
public class EmergencySignalClient {

    public static void main(String[] args) {
        Scanner scanner = new Scanner(System.in);

        System.out.println("=== Emergency Signal Test Client ===");

        // Ask for server IP / hostname
        System.out.print("Enter TrafficControl server IP/hostname (blank for localhost): ");
        String hostInput = scanner.nextLine().trim();
        final String host = hostInput.isEmpty() ? "localhost" : hostInput;

        // Ask for port
        System.out.print("Enter server port (blank for 5000): ");
        String portInput = scanner.nextLine().trim();
        final int port = portInput.isEmpty() ? 5000 : Integer.parseInt(portInput);

        System.out.println("Connecting to " + host + ":" + port);
        System.out.println("Type one of: AMBULANCE | POLICE | VIP | EXIT");

        while (true) {
            System.out.print("Send Emergency: ");
            String input = scanner.nextLine().trim();

            if (input.equalsIgnoreCase("EXIT")) {
                System.out.println("Closing client.");
                break;
            }

            sendEmergencySignal(host, port, input);
        }

        scanner.close();
    }

    private static void sendEmergencySignal(String host, int port, String message) {
        // Connect to the server on given host:port
        try (Socket socket = new Socket(host, port);
             PrintWriter out = new PrintWriter(
                     new OutputStreamWriter(socket.getOutputStream()), true)) {

            out.println(message); // send one line message
            System.out.println("Sent: " + message + " to " + host + ":" + port);

        } catch (IOException e) {
            System.out.println("⚠ Unable to send signal to " + host + ":" + port);
            System.out.println("   Error: " + e.getMessage());
            System.out.println("   Is TrafficControlApp running and reachable?");
        }
    }
}




