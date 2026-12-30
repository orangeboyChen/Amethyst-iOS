import UIKit
import AuthenticationServices

@MainActor
@objc(HomelabLogin)
final class LoginView: UIViewController {
    private let server = UITextField()
    private let play = UIButton(type: .custom)
    private let defaultsKey = "userServer.v1"
    private let settings = UIButton(configuration: .plain())
    private let defaults = UserDefaults.standard
    private var auth: MicrosoftLogin?
    private var startGame: (([String: String], String) -> Void)?

    @objc init(start: @escaping ([String: String], String) -> Void) {
        self.startGame = start
        super.init(nibName: nil, bundle: nil)
        modalPresentationStyle = .fullScreen
    }

    required init?(coder: NSCoder) { fatalError("Use init(start:)") }

    override func viewDidLoad() {
        super.viewDidLoad()
        view.backgroundColor = .systemBackground
        let guide = view.safeAreaLayoutGuide
        server.text = defaults.string(forKey: defaultsKey)
        server.attributedPlaceholder = NSAttributedString(
            string: "服务器地址", attributes: [.foregroundColor: UIColor.secondaryLabel]
        )
        server.accessibilityLabel = "服务器地址"
        server.autocapitalizationType = .none
        server.autocorrectionType = .no
        server.smartDashesType = .no
        server.spellCheckingType = .no
        server.keyboardType = .URL
        server.clearButtonMode = .whileEditing
        server.returnKeyType = .go
        server.enablesReturnKeyAutomatically = true
        server.font = .systemFont(ofSize: 16)
        server.layer.cornerRadius = 9
        server.backgroundColor = .secondarySystemBackground
        server.translatesAutoresizingMaskIntoConstraints = false
        let icon = UIImageView(image: UIImage(systemName: "server.rack"))
        icon.tintColor = .secondaryLabel
        icon.contentMode = .center
        let leading = UIView(frame: CGRect(x: 0, y: 0, width: 42, height: 44))
        icon.frame = leading.bounds
        leading.addSubview(icon)
        server.leftView = leading
        server.leftViewMode = .always
        server.addAction(UIAction { [weak self] _ in self?.signIn() }, for: .editingDidEndOnExit)
        server.addAction(UIAction { [weak self] _ in
            guard let self, self.server.text?.isEmpty == true else { return }
            self.defaults.removeObject(forKey: self.defaultsKey)
        }, for: .editingChanged)
        view.addSubview(server)
        play.translatesAutoresizingMaskIntoConstraints = false
        play.addAction(UIAction { [weak self] _ in self?.signIn() }, for: .touchUpInside)
        settings.setImage(UIImage(systemName: "gearshape"), for: .normal)
        settings.accessibilityLabel = "退出登录"
        settings.translatesAutoresizingMaskIntoConstraints = false
        settings.addAction(UIAction { [weak self] _ in self?.signOut() }, for: .touchUpInside)
        view.addSubview(play)
        view.addSubview(settings)
        NSLayoutConstraint.activate([
            play.centerXAnchor.constraint(equalTo: guide.centerXAnchor),
            server.centerXAnchor.constraint(equalTo: guide.centerXAnchor),
            server.bottomAnchor.constraint(equalTo: guide.centerYAnchor, constant: -7),
            server.widthAnchor.constraint(equalTo: play.widthAnchor),
            server.heightAnchor.constraint(equalToConstant: 48),
            play.topAnchor.constraint(equalTo: guide.centerYAnchor, constant: 7),
            play.widthAnchor.constraint(equalToConstant: 252),
            play.heightAnchor.constraint(equalToConstant: 48),
            settings.trailingAnchor.constraint(equalTo: guide.trailingAnchor, constant: -10),
            settings.topAnchor.constraint(equalTo: guide.topAnchor, constant: 6),
            settings.widthAnchor.constraint(equalToConstant: 44),
            settings.heightAnchor.constraint(equalToConstant: 44)
        ])
        updateButton()
    }

    override func viewDidAppear(_ animated: Bool) {
        super.viewDidAppear(animated)
        if auth == nil { bindAccount() }
    }

    private func bindAccount() {
        if let window = view.window {
            auth = MicrosoftLogin(window: window)
        }
        updateButton()
    }

    private func updateButton() {
        let signedIn = auth?.hasSession == true
        play.accessibilityLabel = signedIn ? "进入游戏" : "使用 Microsoft 登录"
        if signedIn {
            play.setImage(nil, for: .normal)
            play.configuration = .filled()
            play.configuration?.title = "进入游戏"
        } else {
            play.configuration = nil
            play.setTitle(nil, for: .normal)
            let logo = UIImage(named: "MicrosoftLogin")?.withRenderingMode(.alwaysOriginal)
            play.setImage(logo, for: .normal)
            play.imageView?.contentMode = .scaleAspectFit
            play.contentHorizontalAlignment = .fill
            play.contentVerticalAlignment = .fill
        }
        settings.isHidden = !signedIn
    }

    private func message(_ text: String) {
        let alert = UIAlertController(title: text, message: nil, preferredStyle: .alert)
        alert.addAction(UIAlertAction(title: "好", style: .default))
        present(alert, animated: true)
    }

    private func signOut() {
        let sheet = UIAlertController(title: "退出登录？", message: nil, preferredStyle: .alert)
        sheet.addAction(UIAlertAction(title: "退出登录", style: .destructive) { [weak self] _ in
            guard let self else { return }
            do {
                try auth?.logout()
                updateButton()
            } catch { message(error.localizedDescription) }
        })
        sheet.addAction(UIAlertAction(title: "取消", style: .cancel))
        present(sheet, animated: true)
    }

    static func validServer(_ host: String) -> Bool {
        guard !host.isEmpty, host.count <= 255,
              host.wholeMatch(of: /(?:[a-zA-Z0-9_](?:[a-zA-Z0-9_-]*[a-zA-Z0-9_])?(?:\.[a-zA-Z0-9_](?:[a-zA-Z0-9_-]*[a-zA-Z0-9_])?)*|\[[0-9a-fA-F:]+\])(?::[0-9]{1,5})?/) != nil,
              let parsed = URLComponents(string: "minecraft://" + host),
              let hostname = parsed.host, !hostname.isEmpty else { return false }
        return (1...65535).contains(parsed.port ?? 25565)
    }

    private func signIn() {
        guard play.isEnabled else { return }
        let address = (server.text ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
        guard Self.validServer(address) else {
            if address.isEmpty { server.becomeFirstResponder() }
            else { message("服务器地址无效") }
            return
        }
        view.endEditing(true)
        defaults.set(address, forKey: defaultsKey)
        server.text = address
        guard let auth else { message("请重试登录"); return }
        server.isEnabled = false
        settings.isEnabled = false
        play.isEnabled = false
        play.alpha = 0.55
        Task {
            do {
                let profile = try await auth.login()
                let start = startGame
                startGame = nil
                dismiss(animated: false) { start?(profile, address) }
            } catch {
                play.alpha = 1
                server.isEnabled = true
                play.isEnabled = true
                settings.isEnabled = true
                updateButton()
                if (error as? ASWebAuthenticationSessionError)?.code != .canceledLogin {
                    message(error.localizedDescription)
                }
            }
        }
    }
}
