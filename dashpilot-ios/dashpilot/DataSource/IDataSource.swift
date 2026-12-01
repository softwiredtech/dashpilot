protocol CanSignalSource: AnyObject {
    func setAppCanMessages(_ messages: [CanMessageRef])
    // nil when the message was not declared or no frame carrying the signal has arrived.
    func canSignal(message: String, signal: String) -> Double?
}

protocol IDataSource: AnyObject {
    func connect(address: String)
    func disconnect()
    var incomingMessages: AsyncStream<CarState> { get }
}
