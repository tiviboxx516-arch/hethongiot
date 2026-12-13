import Foundation

enum ApiError: LocalizedError {
    case badURL
    case http(Int)
    case empty

    var errorDescription: String? {
        switch self {
        case .badURL: return "Địa chỉ không hợp lệ"
        case .http(let code): return "Máy chủ trả về mã \(code)"
        case .empty: return "Không có dữ liệu"
        }
    }
}

enum ApiClient {
    static func get<T: Decodable>(_ urlString: String, timeout: TimeInterval = 8) async throws -> T {
        guard let url = URL(string: urlString) else { throw ApiError.badURL }
        var request = URLRequest(url: url)
        request.timeoutInterval = timeout
        request.cachePolicy = .reloadIgnoringLocalCacheData
        let (data, response) = try await URLSession.shared.data(for: request)
        if let http = response as? HTTPURLResponse, !(200..<300).contains(http.statusCode) {
            throw ApiError.http(http.statusCode)
        }
        return try JSONDecoder().decode(T.self, from: data)
    }
}
