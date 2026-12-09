import React from 'react';

class ErrorBoundary extends React.Component {
  constructor(props) {
    super(props);
    this.state = { hasError: false, error: null };
  }

  static getDerivedStateFromError(error) {
    return { hasError: true, error };
  }

  componentDidCatch(error, errorInfo) {
    console.error('Error caught by boundary:', error, errorInfo);
  }

  render() {
    if (this.state.hasError) {
      return (
        <div className="min-h-screen flex items-center justify-center bg-[#E2E9E2]">
          <div className="bg-[#F7FAF7] p-8 rounded-2xl shadow-lg border border-[#C8D4C8] max-w-md text-center">
            <div className="text-6xl mb-4">⚠️</div>
            <h2 className="text-2xl font-bold text-[#0C2A3A] mb-4">Component Error</h2>
            <p className="text-[#43606E] mb-6">
              Something went wrong in the Shipments component. Please refresh the page or contact support.
            </p>
            <button
              onClick={() => window.location.reload()}
              className="bg-[#0C2A3A] text-[#F7FAF7] px-6 py-3 rounded-xl font-semibold hover:bg-[#16445C] transition-all"
            >
              Refresh Page
            </button>
            <details className="mt-4 text-left">
              <summary className="cursor-pointer text-sm text-[#43606E]">Error Details</summary>
              <pre className="text-xs text-red-600 mt-2 whitespace-pre-wrap">
                {this.state.error?.toString()}
              </pre>
            </details>
          </div>
        </div>
      );
    }

    return this.props.children;
  }
}

export default ErrorBoundary;