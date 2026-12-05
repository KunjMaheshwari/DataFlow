use std::io::{Read, Write};
use std::net::{IpAddr, Ipv4Addr, SocketAddr, TcpStream};
use std::time::Duration;

/// Minimal zero-dependency loopback HTTP/1.1 client used exclusively by the Tauri
/// supervisor to verify backend health and initiate graceful shutdown.
/// Never logs or exposes the session token.
pub fn check_health(port: u16, token: &str) -> Result<bool, String> {
    let status = send_loopback_request("GET", port, "/api/v1/system/health", token)?;
    Ok(status == 200)
}

pub fn request_shutdown(port: u16, token: &str) -> Result<bool, String> {
    let status = send_loopback_request("POST", port, "/api/v1/system/shutdown", token)?;
    Ok(status == 202 || status == 200)
}

fn send_loopback_request(method: &str, port: u16, path: &str, token: &str) -> Result<u16, String> {
    let addr = SocketAddr::new(IpAddr::V4(Ipv4Addr::LOCALHOST), port);
    let mut stream = TcpStream::connect_timeout(&addr, Duration::from_secs(2))
        .map_err(|e| format!("Loopback connect to 127.0.0.1:{} failed: {}", port, e))?;

    let _ = stream.set_read_timeout(Some(Duration::from_secs(3)));
    let _ = stream.set_write_timeout(Some(Duration::from_secs(2)));

    let request = format!(
        "{method} {path} HTTP/1.1\r\n\
         Host: 127.0.0.1:{port}\r\n\
         Accept: application/json\r\n\
         X-DayFlow-Token: {token}\r\n\
         Content-Length: 0\r\n\
         Connection: close\r\n\r\n"
    );

    stream
        .write_all(request.as_bytes())
        .map_err(|e| format!("Failed writing loopback request: {}", e))?;
    stream
        .flush()
        .map_err(|e| format!("Failed flushing loopback request: {}", e))?;

    let mut response = String::new();
    let _ = stream.read_to_string(&mut response);
    parse_http_status(&response)
}

fn parse_http_status(response: &str) -> Result<u16, String> {
    let first_line = response
        .lines()
        .next()
        .ok_or_else(|| "Empty HTTP response from local backend".to_string())?;
    let code_str = first_line
        .split_whitespace()
        .nth(1)
        .ok_or_else(|| format!("Malformed HTTP status line: {}", first_line))?;
    code_str
        .parse::<u16>()
        .map_err(|e| format!("Invalid HTTP status code '{}': {}", code_str, e))
}

#[cfg(test)]
mod tests {
    use super::*;
    use std::net::TcpListener;
    use std::thread;

    #[test]
    fn should_send_loopback_health_request_with_token_header() {
        let listener = TcpListener::bind("127.0.0.1:0").expect("bind loopback");
        let port = listener.local_addr().unwrap().port();
        let expected_token = "abcdef0123456789abcdef0123456789abcdef0123456789abcdef0123456789";

        let server = thread::spawn(move || {
            let (mut sock, _) = listener.accept().unwrap();
            let mut buf = [0u8; 1024];
            let n = sock.read(&mut buf).unwrap();
            let req = String::from_utf8_lossy(&buf[..n]).to_string();
            let resp = "HTTP/1.1 200 OK\r\nContent-Length: 2\r\nConnection: close\r\n\r\n{}";
            sock.write_all(resp.as_bytes()).unwrap();
            req
        });

        let ok = check_health(port, expected_token).expect("health check should succeed");
        assert!(ok);

        let received = server.join().unwrap();
        assert!(received.contains(&format!("Host: 127.0.0.1:{}", port)));
        assert!(received.contains(&format!("X-DayFlow-Token: {}", expected_token)));
    }
}
